from collections.abc import AsyncIterator, Callable
from contextlib import asynccontextmanager
from datetime import datetime
from uuid import UUID

from sqlalchemy import case, delete, literal, or_, select, text
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import (
    DmBindingModel,
    PushCallDeliveryAttemptModel,
    PushChatDeliveryAttemptModel,
    PushDeliveryInstallation,
    PushSessionRevocationModel,
    ScopeMuteModel,
    ServerBindingModel,
    UserMuteModel,
)
from app.adapter.outbound.persistence.push_destination_invalidation import (
    invalidate_push_generation,
)
from app.application.model.chat_push import ChannelMessagePush, DirectMessagePush, PushMute
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import PushDestination
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable


def active_installations(environment: str, now: datetime):
    installation = PushDeliveryInstallation
    revoked = (
        select(1)
        .where(
            PushSessionRevocationModel.environment == installation.environment,
            PushSessionRevocationModel.session_id == installation.session_id,
        )
        .exists()
    )
    return (
        installation.environment == environment,
        installation.push_token.is_not(None),
        installation.expires_at > now,
        installation.paused.is_(False),
        ~revoked,
    )


def active_user_mute(environment: str, owner: str, target: str, now: datetime):
    mute = UserMuteModel
    return (
        mute.environment == environment,
        mute.owner == owner,
        mute.target == target,
        or_(mute.muted_until.is_(None), mute.muted_until > now),
    )


class SqlAlchemyChatPushStore:
    def __init__(
        self,
        sessions: async_sessionmaker[AsyncSession],
        *,
        bindings_changed: Callable[[], None] = lambda: None,
    ) -> None:
        self._sessions = sessions
        self._bindings_changed = bindings_changed

    @asynccontextmanager
    async def _transaction(self) -> AsyncIterator[AsyncSession]:
        try:
            async with self._sessions.begin() as session:
                yield session
        except SQLAlchemyError as error:
            raise InstallationStoreUnavailable from error

    @asynccontextmanager
    async def claim_binding_reconciliation(
        self, environment: str, bucket: int | None
    ) -> AsyncIterator[bool | None]:
        async with self._transaction() as session:
            locked = await session.scalar(
                text("SELECT pg_try_advisory_xact_lock(18186, hashtext(:environment))"),
                {"environment": environment},
            )
            if not locked:
                yield None
                return
            if bucket is None:
                yield True
                return
            claimed = await session.scalar(
                text("""
                    INSERT INTO push_binding_reconciliations (environment, last_bucket)
                    VALUES (:environment, :bucket)
                    ON CONFLICT (environment) DO UPDATE SET last_bucket = EXCLUDED.last_bucket
                    WHERE push_binding_reconciliations.last_bucket <> EXCLUDED.last_bucket
                    RETURNING 1
                    """),
                {"environment": environment, "bucket": bucket},
            )
            yield claimed is not None

    @staticmethod
    def _destinations():
        installation = PushDeliveryInstallation
        return select(
            installation.installation_id,
            installation.destination_version,
            installation.provider,
            installation.push_token,
            case((installation.linked, installation.username)),
            case((installation.linked, installation.session_id)),
        )

    async def claim_delivery(
        self,
        environment: str,
        destination: PushDestination,
        notification: DirectMessagePush | ChannelMessagePush,
        now: datetime,
    ) -> bool:
        installation = PushDeliveryInstallation
        scope = "dm" if isinstance(notification, DirectMessagePush) else "channel"
        eligible = select(
            installation.environment,
            literal(scope),
            literal(notification.message_id),
            installation.installation_id,
            installation.username,
            literal(now),
        ).where(
            *active_installations(environment, now),
            installation.linked.is_(True),
            installation.installation_id == destination.installation_id,
            installation.username == destination.recipient_username,
            installation.session_id == destination.session_id,
            installation.destination_version == destination.version,
        )
        async with self._transaction() as session:
            return (
                await session.scalar(
                    insert(PushChatDeliveryAttemptModel)
                    .from_select(
                        [
                            "environment",
                            "scope",
                            "message_id",
                            "destination_id",
                            "username",
                            "attempted_at",
                        ],
                        eligible,
                    )
                    .on_conflict_do_nothing()
                    .returning(PushChatDeliveryAttemptModel.message_id)
                )
                is not None
            )

    async def invalidate_destination(
        self, environment: str, destination: PushDestination, now: datetime
    ) -> None:
        async with self._transaction() as session:
            updated = await invalidate_push_generation(
                session,
                environment,
                destination.installation_id,
                destination.version,
                destination.provider,
                now,
                token=destination.token,
            )
        if updated:
            self._bindings_changed()

    async def call_tokens(
        self, environment: str, recipient: str, now: datetime
    ) -> list[PushDestination]:
        async with self._transaction() as session:
            await session.execute(
                delete(PushCallDeliveryAttemptModel).where(
                    PushCallDeliveryAttemptModel.environment == environment,
                    PushCallDeliveryAttemptModel.expires_at <= now,
                )
            )
            rows = await session.execute(
                self._destinations().where(
                    *active_installations(environment, now),
                    PushDeliveryInstallation.username == recipient,
                )
            )
            return [PushDestination(*row) for row in rows]

    async def claim_call_delivery(
        self, environment: str, destination: PushDestination, call: IncomingCallPush, now: datetime
    ) -> bool:
        if call.expires_at <= now:
            return False
        installation = PushDeliveryInstallation
        eligible = select(
            installation.environment,
            literal(call.call_id),
            installation.installation_id,
            installation.username,
            literal(call.expires_at),
        ).where(
            *active_installations(environment, now),
            installation.installation_id == destination.installation_id,
            installation.username == call.recipient_username,
            installation.destination_version == destination.version,
            installation.provider == destination.provider,
        )
        if destination.session_id is not None:
            eligible = eligible.where(installation.session_id == destination.session_id)
        async with self._transaction() as session:
            return (
                await session.scalar(
                    insert(PushCallDeliveryAttemptModel)
                    .from_select(
                        ["environment", "call_id", "destination_id", "username", "expires_at"],
                        eligible,
                    )
                    .on_conflict_do_nothing()
                    .returning(PushCallDeliveryAttemptModel.call_id)
                )
                is not None
            )

    async def dm_tokens(
        self, environment: str, recipient: str, author: str, now: datetime
    ) -> list[PushDestination]:
        muted = select(1).where(*active_user_mute(environment, recipient, author, now)).exists()
        async with self._transaction() as session:
            rows = await session.execute(
                self._destinations().where(
                    *active_installations(environment, now),
                    PushDeliveryInstallation.username == recipient,
                    ~muted,
                )
            )
            return [PushDestination(*row) for row in rows]

    async def channel_tokens(
        self, environment: str, readers: list[str], notification: ChannelMessagePush, now: datetime
    ) -> list[PushDestination]:
        installation = PushDeliveryInstallation
        muted_author = (
            select(1)
            .where(
                *active_user_mute(
                    environment, installation.username, notification.author_username, now
                )
            )
            .exists()
        )
        mute = ScopeMuteModel
        muted_scope = (
            select(1)
            .where(
                mute.environment == environment,
                mute.owner == installation.username,
                or_(mute.muted_until.is_(None), mute.muted_until > now),
                or_(
                    (mute.scope == "server") & (mute.target == notification.server_id),
                    (mute.scope == "channel") & (mute.target == notification.channel_id),
                ),
            )
            .exists()
        )
        async with self._transaction() as session:
            rows = await session.execute(
                self._destinations().where(
                    *active_installations(environment, now),
                    installation.username.in_(readers),
                    ~muted_author,
                    ~muted_scope,
                )
            )
            return [PushDestination(*row) for row in rows]

    async def active_users(self, environment: str, now: datetime) -> list[str]:
        async with self._transaction() as session:
            return list(
                await session.scalars(
                    select(PushDeliveryInstallation.username)
                    .where(*active_installations(environment, now))
                    .distinct()
                )
            )

    @asynccontextmanager
    async def server_binding_plan(
        self, environment: str, desired: set[UUID], complete: bool
    ) -> AsyncIterator[tuple[set[UUID], set[UUID]]]:
        async with self._transaction() as session:
            if desired:
                await session.execute(
                    insert(ServerBindingModel)
                    .values(
                        [{"environment": environment, "server_id": server} for server in desired]
                    )
                    .on_conflict_do_nothing()
                )
        async with self._transaction() as session:
            locked = await session.scalar(
                text("SELECT pg_try_advisory_xact_lock(18185, hashtext(:environment))"),
                {"environment": environment},
            )
            if not locked:
                yield set(), set()
                return
            tracked = select(ServerBindingModel.server_id).where(
                ServerBindingModel.environment == environment
            )
            obsolete = set(await session.scalars(tracked)) - desired if complete else set()
            yield desired, obsolete
            if obsolete:
                await session.execute(
                    delete(ServerBindingModel).where(
                        ServerBindingModel.environment == environment,
                        ServerBindingModel.server_id.in_(obsolete),
                    )
                )

    async def put_scope_mute(
        self, environment: str, owner: str, scope: str, target: UUID, mute: PushMute
    ) -> None:
        async with self._transaction() as session:
            await session.execute(
                insert(ScopeMuteModel)
                .values(
                    environment=environment,
                    owner=owner,
                    scope=scope,
                    target=target,
                    muted_until=mute.muted_until,
                )
                .on_conflict_do_update(
                    index_elements=["environment", "owner", "scope", "target"],
                    set_={"muted_until": mute.muted_until},
                )
            )

    async def get_scope_mute(
        self, environment: str, owner: str, scope: str, target: UUID, now: datetime
    ) -> PushMute | None:
        async with self._transaction() as session:
            row = await session.get(ScopeMuteModel, (environment, owner, scope, target))
            if row is None or (row.muted_until is not None and row.muted_until <= now):
                return None
            return PushMute(row.muted_until)

    async def delete_scope_mute(
        self, environment: str, owner: str, scope: str, target: UUID
    ) -> None:
        mute = ScopeMuteModel
        async with self._transaction() as session:
            await session.execute(
                delete(mute).where(
                    mute.environment == environment,
                    mute.owner == owner,
                    mute.scope == scope,
                    mute.target == target,
                )
            )

    async def put_user_mute(
        self, environment: str, owner: str, target: str, mute: PushMute
    ) -> None:
        async with self._transaction() as session:
            await session.execute(
                insert(UserMuteModel)
                .values(
                    environment=environment,
                    owner=owner,
                    target=target,
                    muted_until=mute.muted_until,
                )
                .on_conflict_do_update(
                    index_elements=["environment", "owner", "target"],
                    set_={"muted_until": mute.muted_until},
                )
            )

    async def get_user_mute(
        self, environment: str, owner: str, target: str, now: datetime
    ) -> PushMute | None:
        async with self._transaction() as session:
            row = await session.scalar(
                select(UserMuteModel).where(*active_user_mute(environment, owner, target, now))
            )
            return PushMute(row.muted_until) if row is not None else None

    async def delete_user_mute(self, environment: str, owner: str, target: str) -> None:
        async with self._transaction() as session:
            await session.execute(
                delete(UserMuteModel).where(
                    UserMuteModel.environment == environment,
                    UserMuteModel.owner == owner,
                    UserMuteModel.target == target,
                )
            )

    @asynccontextmanager
    async def dm_binding_plan(
        self, environment: str, now: datetime
    ) -> AsyncIterator[tuple[set[str], set[str]]]:
        active = (
            select(PushDeliveryInstallation.username)
            .where(*active_installations(environment, now))
            .distinct()
        )
        # Record candidates before touching the broker so a partial bind can be cleaned up.
        async with self._transaction() as session:
            await session.execute(
                insert(DmBindingModel)
                .from_select(
                    ["environment", "username"],
                    select(literal(environment), active.subquery().c.username),
                )
                .on_conflict_do_nothing()
            )

        async with self._transaction() as session:
            locked = await session.scalar(
                text("SELECT pg_try_advisory_xact_lock(18184, hashtext(:environment))"),
                {"environment": environment},
            )
            if not locked:
                yield set(), set()
                return
            tracked = select(DmBindingModel.username).where(
                DmBindingModel.environment == environment
            )
            known = set(await session.scalars(tracked))
            desired = known & set(await session.scalars(active))
            obsolete = known - desired
            yield desired, obsolete
            if obsolete:
                await session.execute(
                    delete(DmBindingModel).where(
                        DmBindingModel.environment == environment,
                        DmBindingModel.username.in_(obsolete),
                    )
                )
