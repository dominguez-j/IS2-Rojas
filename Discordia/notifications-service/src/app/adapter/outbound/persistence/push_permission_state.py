from collections.abc import AsyncIterator, Callable
from contextlib import asynccontextmanager
from dataclasses import asdict
from datetime import datetime, timedelta
from uuid import UUID, uuid4

from sqlalchemy import BigInteger, Boolean, DateTime, String, Uuid, and_, func, select, update
from sqlalchemy.dialects.postgresql import ARRAY, JSONB, insert
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker
from sqlalchemy.orm import Mapped, mapped_column

from app.adapter.outbound.persistence.binding_projection import mark_account
from app.adapter.outbound.persistence.models import Base
from app.adapter.outbound.persistence.permission_protocol import (
    PermissionEpochModel,
    PermissionObligationModel,
    PermissionProtocolStore,
    ReaderRevisionModel,
)
from app.application.model.chat_push import ChannelMessagePush
from app.application.port.outbound.push_permission_state import (
    AuthorizationChange,
    PermissionChange,
    PermissionLookup,
    PermissionRequest,
    PermissionScope,
    PermissionStateUnavailable,
)

_WAIT = timedelta(seconds=15)
_MAX_WAITERS = 100
_MAX_PAGES = 100


class AuthorizationInboxModel(Base):
    __tablename__ = "push_authorization_inbox"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    event_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    server_id: Mapped[UUID] = mapped_column(Uuid)
    channel_ids: Mapped[list[UUID]] = mapped_column(ARRAY(Uuid))
    recorded_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.clock_timestamp()
    )


class PermissionGenerationModel(Base):
    __tablename__ = "push_permission_generations"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    kind: Mapped[str] = mapped_column(String(16), primary_key=True)
    owner: Mapped[str] = mapped_column(String(128), primary_key=True)
    generation: Mapped[UUID] = mapped_column(Uuid)


class PermissionLookupModel(Base):
    __tablename__ = "push_permission_lookups"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    kind: Mapped[str] = mapped_column(String(16), primary_key=True)
    owner: Mapped[str] = mapped_column(String(128), primary_key=True)
    subject: Mapped[str] = mapped_column(String(36), primary_key=True)
    generation: Mapped[UUID] = mapped_column(Uuid)
    permission_epoch: Mapped[int] = mapped_column(BigInteger, default=1)
    snapshot: Mapped[list[str] | None] = mapped_column(JSONB(none_as_null=True))
    snapshot_expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    source_revision: Mapped[int | None] = mapped_column(BigInteger)
    candidate_revision: Mapped[int | None] = mapped_column(BigInteger)
    request_id: Mapped[UUID | None] = mapped_column(Uuid)
    previous_request_id: Mapped[UUID | None] = mapped_column(Uuid)
    trigger_id: Mapped[UUID | None] = mapped_column(Uuid)
    deadline: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    published: Mapped[bool] = mapped_column(Boolean, default=False)
    suspect: Mapped[bool] = mapped_column(Boolean, default=False)
    cursors: Mapped[list[str]] = mapped_column(JSONB, default=list)
    collected: Mapped[list[str]] = mapped_column(JSONB, default=list)
    pending: Mapped[dict[str, dict[str, str]]] = mapped_column(JSONB, default=dict)


class SqlAlchemyPushPermissionState:
    def __init__(
        self,
        sessions: async_sessionmaker[AsyncSession],
        environment: str,
        *,
        clock: Callable[[], datetime] | None = None,
        protocol: PermissionProtocolStore | None = None,
    ) -> None:
        self._sessions = sessions
        self._environment = environment
        self._clock = clock
        self._protocol = protocol

    async def current(self, scope: PermissionScope) -> tuple[str, ...] | None:
        lookup = PermissionLookupModel
        generation = PermissionGenerationModel
        async with self._transaction() as session:
            clock = self._clock() if self._clock else func.clock_timestamp()
            result = await session.scalar(
                select(lookup.snapshot)
                .join(
                    generation,
                    and_(
                        lookup.environment == generation.environment,
                        lookup.kind == generation.kind,
                        lookup.owner == generation.owner,
                        lookup.generation == generation.generation,
                    ),
                )
                .where(
                    lookup.environment == self._environment,
                    lookup.kind == scope.kind,
                    lookup.owner == scope.owner,
                    lookup.subject == scope.subject,
                    lookup.snapshot_expires_at > clock,
                    lookup.permission_epoch
                    == (
                        func.coalesce(
                            select(PermissionEpochModel.adopted)
                            .where(PermissionEpochModel.environment == self._environment)
                            .scalar_subquery(),
                            1,
                        )
                        if self._protocol
                        else 1
                    ),
                    lookup.suspect.is_(False),
                )
            )
            return tuple(result) if result is not None else None

    async def admit(
        self,
        scope: PermissionScope,
        event: ChannelMessagePush | None = None,
    ) -> PermissionLookup:
        snapshot = await self.current(scope)
        if snapshot is not None:
            return PermissionLookup(snapshot=snapshot)
        async with self._transaction() as session:
            epoch = (await self._protocol.lock(session)).adopted if self._protocol else 1
            generation = await self._lock_generation(session, scope)
            now = await self._now(session)
            key = self._key(scope)
            row = await session.get(PermissionLookupModel, key, with_for_update=True)
            if row is None:
                row = PermissionLookupModel(
                    environment=key[0],
                    kind=key[1],
                    owner=key[2],
                    subject=key[3],
                    generation=generation.generation,
                    permission_epoch=epoch,
                    pending={},
                )
                session.add(row)
            if (
                row.generation == generation.generation
                and row.permission_epoch == epoch
                and not row.suspect
                and row.snapshot_expires_at is not None
                and row.snapshot_expires_at > now
            ):
                return PermissionLookup(snapshot=tuple(row.snapshot))
            trigger = event.message_id if event is not None else None
            if (
                row.generation == generation.generation
                and row.permission_epoch == epoch
                and row.deadline is not None
            ):
                if row.deadline <= now and event is not None and str(trigger) in row.pending:
                    return PermissionLookup()
                if row.deadline > now and (row.suspect or row.snapshot is None):
                    self._queue(row, event)
                    if row.suspect:
                        self._restart_suspect(row)
                        row.trigger_id = trigger
                        return PermissionLookup(request=self._request(scope, row))
                    if not row.published and (event is None or row.trigger_id == trigger):
                        return PermissionLookup(request=self._request(scope, row))
                    return PermissionLookup()
            row.generation = generation.generation
            if row.permission_epoch != epoch:
                row.source_revision = None
                row.permission_epoch = epoch
            row.snapshot = None
            row.snapshot_expires_at = None
            row.request_id = uuid4()
            row.previous_request_id = None
            row.trigger_id = trigger
            row.deadline = now + _WAIT
            row.published = False
            row.cursors = []
            row.collected = []
            row.pending = {}
            row.candidate_revision = None
            row.suspect = False
            self._queue(row, event)
            return PermissionLookup(request=self._request(scope, row))

    async def resolve(
        self,
        scope: PermissionScope,
        request_id: UUID,
        items: list[str] | None,
        cursor: str | None = None,
        revision: int | None = None,
        epoch: int = 1,
    ) -> PermissionLookup:
        async with self._transaction() as session:
            if self._protocol and (await self._protocol.lock(session)).adopted != epoch:
                return PermissionLookup()
            generation = await self._lock_generation(session, scope, create=False)
            row = await session.get(PermissionLookupModel, self._key(scope), with_for_update=True)
            if (
                row is None
                or generation is None
                or row.generation != generation.generation
                or row.permission_epoch != epoch
                or row.deadline is None
                or row.deadline <= await self._now(session)
            ):
                return PermissionLookup()
            if request_id == row.previous_request_id and not row.published:
                return PermissionLookup(request=self._request(scope, row))
            if request_id != row.request_id:
                return PermissionLookup()
            if row.suspect:
                if not row.pending:
                    return PermissionLookup()
                self._restart_suspect(row)
                return PermissionLookup(request=self._request(scope, row))
            if row.snapshot_expires_at is not None and row.snapshot_expires_at > await self._now(
                session
            ):
                return self._completed(row)
            if self._protocol and epoch > 1 and items is not None:
                floor = await self._required_revision(session, scope, epoch)
                if revision is None or revision < floor:
                    # A single fresh attempt may recover replica lag within the 15 s deadline.
                    if scope.kind == "memberships" and row.previous_request_id is None:
                        row.previous_request_id = request_id
                        row.request_id = uuid4()
                        row.published = False
                        return PermissionLookup(request=self._request(scope, row))
                    row.request_id = None
                    row.previous_request_id = None
                    row.published = True
                    row.collected = []
                    return PermissionLookup()
            if (
                items is None
                or (
                    cursor is not None and (cursor in row.cursors or len(row.cursors) >= _MAX_PAGES)
                )
                or (
                    row.source_revision is not None
                    and (revision is None or revision < row.source_revision)
                )
                or (row.cursors and row.candidate_revision != revision)
            ):
                # Keep the original deadline to suppress replays of this admission.
                row.request_id = None
                row.previous_request_id = None
                row.published = True
                row.collected = []
                return PermissionLookup()
            row.collected = list(dict.fromkeys((*row.collected, *items)))
            row.candidate_revision = revision
            if cursor is not None:
                row.cursors = [*row.cursors, cursor]
                row.previous_request_id = request_id
                row.request_id = uuid4()
                row.published = False
                return PermissionLookup(request=self._request(scope, row))
            row.snapshot = row.collected
            row.collected = []
            row.source_revision = revision
            row.snapshot_expires_at = await self._now(session) + timedelta(
                hours=6 if scope.kind == "readers" else 12
            )
            row.published = True
            if self._protocol and scope.kind == "memberships":
                await mark_account(session, self._environment, scope.owner)
                if revision is not None:
                    await self._complete_membership(session, scope.owner, epoch, revision)
            return self._completed(row)

    async def accept(self, event: PermissionChange) -> tuple[str, ...]:
        assert self._protocol is not None and event.change.event_id is not None
        change = event.change
        async with self._transaction() as session:
            adopted = (await self._protocol.lock(session)).adopted
            if event.generation != adopted:
                status = (
                    "GENERACION_PASADA" if event.generation < adopted else "generation-inactive"
                )
                await self._protocol.result(
                    session, change.event_id, event.generation, adopted, status
                )
                return ()
            recorded = await session.scalar(
                insert(PermissionObligationModel)
                .values(
                    environment=self._environment,
                    event_id=change.event_id,
                    generation=adopted,
                    remaining=event.minimum_revisions,
                )
                .on_conflict_do_nothing()
                .returning(PermissionObligationModel.event_id)
            )
            if recorded is not None:
                reader_revision = insert(ReaderRevisionModel).values(
                    environment=self._environment,
                    server_id=change.server_id,
                    generation=adopted,
                    revision=event.reader_revision,
                )
                await session.execute(
                    reader_revision.on_conflict_do_update(
                        index_elements=["environment", "server_id", "generation"],
                        set_={
                            "revision": func.greatest(
                                ReaderRevisionModel.revision, reader_revision.excluded.revision
                            )
                        },
                    )
                )
                await self._invalidate_scope(
                    session, PermissionScope("readers", str(change.server_id)), change.channel_ids
                )
                for username in sorted(event.minimum_revisions):
                    await self._invalidate_scope(session, PermissionScope.memberships(username))
                remaining = event.minimum_revisions
            else:
                # Lock order matches resolve (scope before obligations). A replay does not
                # invalidate a snapshot or hold a scope lock, and reads the committed result.
                row = await session.get(
                    PermissionObligationModel,
                    (self._environment, change.event_id, adopted),
                    with_for_update=True,
                )
                remaining = row.remaining
            if not remaining:
                await self._protocol.result(session, change.event_id, adopted, adopted, "applied")
            return tuple(remaining)

    async def _required_revision(
        self, session: AsyncSession, scope: PermissionScope, generation: int
    ) -> int:
        if scope.kind == "readers":
            row = await session.get(
                ReaderRevisionModel, (self._environment, UUID(scope.owner), generation)
            )
            return row.revision if row else 0
        row = PermissionObligationModel
        return await session.scalar(
            select(
                func.coalesce(func.max(row.remaining[scope.owner].astext.cast(BigInteger)), 0)
            ).where(
                row.environment == self._environment,
                row.generation == generation,
                row.remaining.op("?")(scope.owner),
            )
        )

    async def _complete_membership(
        self, session: AsyncSession, username: str, generation: int, revision: int
    ) -> None:
        row = PermissionObligationModel
        pending = await session.scalars(
            select(row)
            .where(
                row.environment == self._environment,
                row.generation == generation,
                row.remaining.op("?")(username),
            )
            .order_by(row.event_id)
            .with_for_update()
        )
        for obligation in pending:
            floor = obligation.remaining.get(username)
            if floor is None or floor > revision:
                continue
            obligation.remaining = {
                user: version for user, version in obligation.remaining.items() if user != username
            }
            if not obligation.remaining:
                await self._protocol.result(
                    session, obligation.event_id, generation, generation, "applied"
                )

    async def mark_reader_snapshots_suspect(self) -> None:
        async with self._transaction() as session:
            row = PermissionLookupModel
            now = await self._now(session)
            await session.execute(
                update(row)
                .where(
                    row.environment == self._environment,
                    row.kind == "readers",
                    row.snapshot_expires_at > now,
                    row.suspect.is_(False),
                )
                .values(suspect=True)
            )

    @staticmethod
    def _restart_suspect(row: PermissionLookupModel) -> None:
        row.suspect = False
        row.snapshot = None
        row.snapshot_expires_at = None
        row.previous_request_id = row.request_id
        row.request_id = uuid4()
        row.published = False
        row.collected = []
        row.cursors = []
        row.candidate_revision = None

    async def apply_authorization_change(self, change: AuthorizationChange) -> bool:
        readers = PermissionScope("readers", str(change.server_id))
        async with self._transaction() as session:
            if self._protocol and (await self._protocol.lock(session)).adopted != 1:
                return False
            if change.event_id is not None:
                received = await session.scalar(
                    insert(AuthorizationInboxModel)
                    .values(
                        environment=self._environment,
                        event_id=change.event_id,
                        server_id=change.server_id,
                        channel_ids=list(change.channel_ids),
                    )
                    .on_conflict_do_nothing()
                    .returning(AuthorizationInboxModel.event_id)
                )
                if received is None:
                    return False
            await self._invalidate_scope(session, readers, change.channel_ids)
            for username in sorted(set(change.membership_users)):
                await self._invalidate_scope(session, PermissionScope.memberships(username))
                if self._protocol:
                    await mark_account(session, self._environment, username)
            return True

    async def _invalidate_scope(
        self,
        session: AsyncSession,
        scope: PermissionScope,
        channels: tuple[UUID, ...] = (),
    ) -> None:
        generation = await self._lock_generation(session, scope)
        row = PermissionLookupModel
        targets = update(row).where(
            row.environment == self._environment, row.kind == scope.kind, row.owner == scope.owner
        )
        if channels:
            targets = targets.where(row.subject.in_([str(channel) for channel in channels]))
        else:
            generation.generation = uuid4()
        await session.execute(
            targets.values(
                snapshot=None,
                snapshot_expires_at=None,
                pending={},
                request_id=None,
                previous_request_id=None,
                trigger_id=None,
                deadline=None,
                collected=[],
                cursors=[],
                candidate_revision=None,
                suspect=False,
                published=False,
            )
        )

    async def published(self, request: PermissionRequest) -> None:
        async with self._transaction() as session:
            await self._lock_generation(session, request.scope, create=False)
            row = await session.get(
                PermissionLookupModel, self._key(request.scope), with_for_update=True
            )
            if row is not None and row.request_id == request.request_id:
                row.published = True

    async def delivered(self, scope: PermissionScope, request_id: UUID, message_id: UUID) -> None:
        async with self._transaction() as session:
            await self._lock_generation(session, scope, create=False)
            row = await session.get(PermissionLookupModel, self._key(scope), with_for_update=True)
            if row is not None and row.request_id == request_id and str(message_id) in row.pending:
                row.pending = {
                    key: event for key, event in row.pending.items() if key != str(message_id)
                }

    def _key(self, scope: PermissionScope) -> tuple[str, str, str, str]:
        return self._environment, scope.kind, scope.owner, scope.subject

    async def _lock_generation(
        self, session: AsyncSession, scope: PermissionScope, *, create: bool = True
    ) -> PermissionGenerationModel | None:
        key = self._key(scope)[:3]
        if create:
            await session.execute(
                insert(PermissionGenerationModel)
                .values(environment=key[0], kind=key[1], owner=key[2], generation=uuid4())
                .on_conflict_do_nothing()
            )
        return await session.get(PermissionGenerationModel, key, with_for_update=True)

    async def _now(self, session: AsyncSession) -> datetime:
        return (
            self._clock() if self._clock else await session.scalar(select(func.clock_timestamp()))
        )

    @asynccontextmanager
    async def _transaction(self) -> AsyncIterator[AsyncSession]:
        try:
            async with self._sessions.begin() as session:
                yield session
        except SQLAlchemyError as error:
            raise PermissionStateUnavailable from error

    @staticmethod
    def _queue(row: PermissionLookupModel, event: ChannelMessagePush | None) -> None:
        if (
            event is None
            or len(row.pending) >= _MAX_WAITERS
            or str(event.message_id) in row.pending
        ):
            return
        data = asdict(event)
        row.pending = {
            **row.pending,
            str(event.message_id): {key: str(value) for key, value in data.items()},
        }

    @staticmethod
    def _request(scope: PermissionScope, row: PermissionLookupModel) -> PermissionRequest:
        return PermissionRequest(
            scope, row.request_id, row.cursors[-1] if row.cursors else None, row.permission_epoch
        )

    @staticmethod
    def _completed(row: PermissionLookupModel) -> PermissionLookup:
        return PermissionLookup(
            snapshot=tuple(row.snapshot),
            pending=tuple(
                ChannelMessagePush(
                    UUID(data["message_id"]),
                    UUID(data["server_id"]),
                    UUID(data["channel_id"]),
                    data["author_username"],
                    data["content_slice"],
                )
                for data in row.pending.values()
            ),
        )
