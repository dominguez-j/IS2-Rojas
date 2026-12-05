import json
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from datetime import datetime, timedelta
from uuid import UUID, uuid4

from sqlalchemy import func, select, text, update
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.exc import IntegrityError, SQLAlchemyError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import (
    PushDeliveryInstallation,
    PushDestinationModel,
    PushInstallationAccountModel,
    PushInstallationModel,
    PushSessionRevocationModel,
)
from app.application.port.outbound.push_installation_repository import (
    InstallationConflict,
    InstallationLease,
    InstallationNotFound,
    InstallationRegistration,
    InstallationScope,
    InstallationSessionRevoked,
    InstallationStoreUnavailable,
    InstallationTokenConflict,
    LegacyInstallationDisabled,
    LinkedInstallationScope,
    PushDestinationRotation,
    PushTransportRegistration,
)


class SqlAlchemyPushInstallationRepository:
    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def get_transport(self, scope: LinkedInstallationScope) -> UUID:
        async with self._transaction() as session:
            await self._check_linked_session(session, scope)
            return (await self._owned_destination(session, scope)).generation

    async def put_transport(self, registration: PushTransportRegistration) -> UUID:
        scope = registration.scope
        token = registration.token
        identity = json.loads(token)["endpoint"] if registration.provider == "webpush" else token
        async with self._transaction() as session:
            await self._check_linked_session(session, scope, writing=True)
            await session.execute(
                text("SELECT pg_advisory_xact_lock(18187, hashtext(:destination))"),
                {"destination": f"{scope.environment}:{scope.installation_id}"},
            )
            key = (scope.environment, scope.installation_id)
            current = await session.get(PushDestinationModel, key, with_for_update=True)
            if current is None and registration.expected_generation is not None:
                raise InstallationConflict
            if current is not None:
                if (current.gateway_installation_id, current.provider, current.platform) != (
                    scope.gateway_installation_id,
                    registration.provider,
                    registration.platform,
                ):
                    raise InstallationTokenConflict
                if current.push_token == token:
                    return current.generation
                if current.generation != registration.expected_generation:
                    raise InstallationConflict
            if (current is None or current.provider_identity != identity) and await session.scalar(
                text("""
                        SELECT EXISTS (
                            SELECT 1 FROM push_legacy_destination_identities
                            WHERE environment = :env AND provider = :provider
                              AND provider_identity = :identity
                        )
                        """),
                {
                    "env": scope.environment,
                    "provider": registration.provider,
                    "identity": identity,
                },
            ):
                raise InstallationTokenConflict
            generation = uuid4()
            if current is None:
                session.add(
                    PushDestinationModel(
                        environment=scope.environment,
                        destination_id=scope.installation_id,
                        gateway_installation_id=scope.gateway_installation_id,
                        platform=registration.platform,
                        provider=registration.provider,
                        push_token=token,
                        provider_identity=identity,
                        generation=generation,
                        updated_at=registration.now,
                    )
                )
            else:
                current.push_token = token
                current.provider_identity = identity
                current.generation = generation
                current.updated_at = registration.now
            return generation

    async def get_association(
        self, scope: LinkedInstallationScope, now: datetime
    ) -> InstallationLease:
        async with self._transaction() as session:
            await self._check_linked_session(session, scope)
            destination = await self._owned_destination(session, scope)
            account = await self._linked_account(session, scope)
            if account is None or account.removed_at is not None:
                raise InstallationNotFound
            return self._association_lease(account, destination, now)

    async def renew_association(
        self,
        scope: LinkedInstallationScope,
        expected_version: UUID | None,
        now: datetime,
        expires_at: datetime,
    ) -> InstallationLease:
        async with self._transaction() as session:
            await self._check_linked_session(session, scope, writing=True)
            # Serialize new associations with each other and transport invalidation.
            destination = await self._owned_destination(session, scope, writing=True)
            if destination.push_token is None:
                raise InstallationConflict
            account = await self._linked_account(session, scope, writing=True)
            if account is None:
                if expected_version is not None:
                    raise InstallationConflict
                account = PushInstallationAccountModel(
                    environment=scope.environment,
                    destination_id=scope.installation_id,
                    username=scope.username,
                    session_id=scope.session_id,
                    registration_version=uuid4(),
                    expires_at=expires_at,
                    updated_at=now,
                    paused=False,
                )
                session.add(account)
                return self._association_lease(account, destination, now)
            same_session = account.session_id == scope.session_id
            if account.removed_at is not None:
                if same_session or expected_version is not None:
                    raise InstallationConflict
            else:
                if same_session and (
                    account.paused or account.expires_at > now + timedelta(days=1)
                ):
                    return self._association_lease(account, destination, now)
                if account.registration_version != expected_version:
                    raise InstallationConflict
            account.session_id = scope.session_id
            account.removed_at = None
            account.registration_version = uuid4()
            if not account.paused:
                account.expires_at = expires_at
            account.updated_at = now
            return self._association_lease(account, destination, now)

    async def set_association_paused(
        self, scope: LinkedInstallationScope, expected_version: UUID, paused: bool, now: datetime
    ) -> UUID:
        async with self._transaction() as session:
            await self._check_linked_session(session, scope, writing=True)
            await self._owned_destination(session, scope)
            account = await self._linked_account(session, scope, writing=True)
            if account is None or account.removed_at is not None:
                raise InstallationNotFound
            if account.paused == paused and account.session_id == scope.session_id:
                return account.registration_version
            if account.registration_version != expected_version:
                raise InstallationConflict
            account.paused = paused
            account.session_id = scope.session_id
            account.registration_version = uuid4()
            account.updated_at = now
            return account.registration_version

    async def remove_association(
        self, scope: LinkedInstallationScope, expected_version: UUID, now: datetime
    ) -> UUID:
        async with self._transaction() as session:
            await self._check_linked_session(session, scope, writing=True)
            await self._owned_destination(session, scope)
            account = await self._linked_account(session, scope, writing=True)
            if account is None or account.session_id != scope.session_id:
                raise InstallationNotFound
            if account.removed_at is not None:
                return account.registration_version
            if account.registration_version != expected_version:
                raise InstallationConflict
            account.removed_at = now
            account.registration_version = uuid4()
            account.updated_at = now
            return account.registration_version

    async def _check_linked_session(
        self, session: AsyncSession, scope: LinkedInstallationScope, *, writing: bool = False
    ) -> None:
        if not await session.scalar(
            text("SELECT 1 FROM push_multicuenta_environments WHERE environment = :env"),
            {"env": scope.environment},
        ):
            raise InstallationStoreUnavailable
        if writing:
            await self._lock_session(session, scope.environment, scope.session_id)
        if await session.get(PushSessionRevocationModel, (scope.environment, scope.session_id)):
            raise InstallationSessionRevoked

    @staticmethod
    async def _owned_destination(
        session: AsyncSession, scope: LinkedInstallationScope, *, writing: bool = False
    ) -> PushDestinationModel:
        destination = await session.get(
            PushDestinationModel,
            (scope.environment, scope.installation_id),
            with_for_update=writing,
        )
        if (
            destination is None
            or destination.gateway_installation_id != scope.gateway_installation_id
        ):
            raise InstallationNotFound
        return destination

    @staticmethod
    async def _linked_account(
        session: AsyncSession, scope: LinkedInstallationScope, *, writing: bool = False
    ) -> PushInstallationAccountModel | None:
        return await session.get(
            PushInstallationAccountModel,
            (scope.environment, scope.installation_id, scope.username),
            with_for_update=writing,
        )

    @staticmethod
    def _association_lease(
        account: PushInstallationAccountModel, destination: PushDestinationModel, now: datetime
    ) -> InstallationLease:
        return InstallationLease(
            account.registration_version,
            account.expires_at,
            account.paused,
            destination.push_token is not None and account.expires_at > now,
        )

    async def rotate_destination(self, rotation: PushDestinationRotation) -> UUID:
        async with self._transaction() as session:
            destination = await session.get(
                PushDestinationModel,
                (rotation.environment, rotation.destination_id),
                with_for_update=True,
            )
            if (
                destination is None
                or destination.gateway_installation_id is None
                or destination.gateway_installation_id != rotation.gateway_installation_id
            ):
                raise InstallationNotFound
            if destination.generation != rotation.expected_generation:
                raise InstallationConflict
            identity = (
                json.loads(rotation.token)["endpoint"]
                if destination.provider == "webpush"
                else rotation.token
            )
            if (
                destination.push_token == rotation.token
                and destination.provider_identity == identity
            ):
                return destination.generation
            destination.push_token = rotation.token
            destination.provider_identity = identity
            destination.generation = uuid4()
            destination.updated_at = rotation.now
            return destination.generation

    async def active_session_ids(
        self, environment: str, now: datetime, after: UUID | None, limit: int
    ) -> list[UUID]:
        installation = PushDeliveryInstallation
        query = (
            select(installation.session_id)
            .where(
                installation.environment == environment,
                installation.push_token.is_not(None),
                installation.expires_at > now,
            )
            .distinct()
            .order_by(installation.session_id)
            .limit(limit)
        )
        if after is not None:
            query = query.where(installation.session_id > after)
        async with self._transaction() as session:
            return list(await session.scalars(query))

    async def get_lease(self, scope: InstallationScope, now: datetime) -> InstallationLease:
        async with self._transaction() as session:
            current = await session.get(
                PushInstallationModel, (scope.environment, scope.installation_id)
            )
            if current is None or current.username != scope.username:
                raise InstallationNotFound
            return InstallationLease(
                current.registration_version,
                current.expires_at,
                current.paused,
                current.push_token is not None and current.expires_at > now,
            )

    async def set_paused(
        self, scope: InstallationScope, expected_version: UUID, paused: bool, now: datetime
    ) -> UUID:
        async with self._transaction() as session:
            await self._check_legacy_write(session, scope.environment)
            await self._lock_session(session, scope.environment, scope.session_id)
            if await session.get(PushSessionRevocationModel, (scope.environment, scope.session_id)):
                raise InstallationSessionRevoked
            current = await self._lock(session, scope)
            if current is None or current.username != scope.username:
                raise InstallationNotFound
            if current.paused == paused:
                return current.registration_version
            if current.registration_version != expected_version:
                raise InstallationConflict
            current.paused = paused
            current.registration_version = uuid4()
            current.updated_at = now
            return current.registration_version

    async def register(self, registration: InstallationRegistration) -> UUID:
        scope = registration.scope
        async with self._transaction() as session:
            await self._check_legacy_write(session, scope.environment)
            await self._lock_session(session, scope.environment, scope.session_id)
            if await session.get(PushSessionRevocationModel, (scope.environment, scope.session_id)):
                raise InstallationSessionRevoked
            current = await self._lock(session, scope)
            if current is None and registration.expected_version is None:
                await self._release_expired_token(session, registration)
                created = await self._insert(session, registration)
                if created is not None:
                    return created
                current = await self._lock(session, scope)
            if current is None:
                raise InstallationConflict
            same_destination = (
                current.push_token == registration.token
                and current.platform == registration.platform
                and current.provider == registration.provider
                and current.username == scope.username
            )
            same_session = current.session_id == scope.session_id
            expires_soon = current.expires_at <= registration.now + timedelta(days=1)
            if same_destination and same_session and not expires_soon:
                return current.registration_version
            if current.registration_version != registration.expected_version:
                raise InstallationConflict
            if same_destination:
                if not same_session or current.expires_at <= registration.now:
                    current.registration_version = uuid4()
                current.session_id = scope.session_id
                if expires_soon:
                    current.expires_at = max(current.expires_at, registration.expires_at)
                current.updated_at = registration.now
                return current.registration_version
            await self._release_expired_token(session, registration)
            if current.username != scope.username:
                current.paused = False
            current.username = scope.username
            current.session_id = scope.session_id
            current.platform = registration.platform
            current.provider = registration.provider
            current.push_token = registration.token
            current.registration_version = uuid4()
            current.expires_at = registration.expires_at
            current.updated_at = registration.now
            return current.registration_version

    async def unregister(
        self, scope: InstallationScope, expected_version: UUID, now: datetime
    ) -> UUID:
        async with self._transaction() as session:
            await self._check_legacy_write(session, scope.environment)
            current = await self._lock(session, scope)
            if current is None or (current.username, current.session_id) != (
                scope.username,
                scope.session_id,
            ):
                raise InstallationNotFound
            if current.push_token is None:
                return current.registration_version
            if current.registration_version != expected_version:
                raise InstallationConflict
            current.push_token = None
            current.registration_version = uuid4()
            current.expires_at = now
            current.updated_at = now
            return current.registration_version

    @staticmethod
    async def _check_legacy_write(session: AsyncSession, environment: str) -> None:
        scope = {"env": environment}
        await session.execute(
            text("SELECT pg_advisory_xact_lock_shared(18188, hashtext(:env))"), scope
        )
        if await session.scalar(
            text("SELECT 1 FROM push_multicuenta_environments WHERE environment = :env"), scope
        ):
            raise LegacyInstallationDisabled

    async def revoke_session(
        self, environment: str, session_id: UUID, occurred_at: datetime
    ) -> int | None:
        async with self._transaction() as session:
            await self._lock_session(session, environment, session_id)
            inserted = await session.scalar(
                insert(PushSessionRevocationModel)
                .values(environment=environment, session_id=session_id, revoked_at=occurred_at)
                .on_conflict_do_nothing()
                .returning(PushSessionRevocationModel.session_id)
            )
            if inserted is None:
                return None
            multicuenta = await session.scalar(
                text("SELECT 1 FROM push_multicuenta_environments WHERE environment = :env"),
                {"env": environment},
            )
            if multicuenta:
                result = await session.execute(
                    update(PushInstallationAccountModel)
                    .where(
                        PushInstallationAccountModel.environment == environment,
                        PushInstallationAccountModel.session_id == session_id,
                        PushInstallationAccountModel.removed_at.is_(None),
                    )
                    .values(
                        removed_at=occurred_at,
                        updated_at=func.greatest(
                            PushInstallationAccountModel.updated_at, occurred_at
                        ),
                    )
                )
                return result.rowcount
            result = await session.execute(
                update(PushInstallationModel)
                .where(
                    PushInstallationModel.environment == environment,
                    PushInstallationModel.session_id == session_id,
                    PushInstallationModel.push_token.is_not(None),
                )
                .values(
                    push_token=None,
                    expires_at=func.least(PushInstallationModel.expires_at, occurred_at),
                    updated_at=func.greatest(PushInstallationModel.updated_at, occurred_at),
                )
            )
            return result.rowcount

    @staticmethod
    async def _lock_session(session: AsyncSession, environment: str, session_id: UUID) -> None:
        # Fence concurrent installs and revocations for this session in the same database.
        await session.execute(
            text("SELECT pg_advisory_xact_lock(18183, hashtext(:scope))"),
            {"scope": f"{environment}:{session_id}"},
        )

    @asynccontextmanager
    async def _transaction(self) -> AsyncIterator[AsyncSession]:
        try:
            async with self._sessions.begin() as session:
                yield session
        except SQLAlchemyError as error:
            if (
                isinstance(error, IntegrityError)
                and getattr(error.orig, "sqlstate", None) == "23505"
            ):
                raise InstallationTokenConflict from error
            raise InstallationStoreUnavailable from error

    @staticmethod
    async def _lock(
        session: AsyncSession, scope: InstallationScope
    ) -> PushInstallationModel | None:
        return await session.scalar(
            select(PushInstallationModel)
            .where(
                PushInstallationModel.environment == scope.environment,
                PushInstallationModel.installation_id == scope.installation_id,
            )
            .with_for_update()
        )

    @staticmethod
    async def _release_expired_token(
        session: AsyncSession, registration: InstallationRegistration
    ) -> None:
        scope = registration.scope
        # An expired association must not reserve a token after a reinstall.
        await session.execute(
            update(PushInstallationModel)
            .where(
                PushInstallationModel.environment == scope.environment,
                PushInstallationModel.installation_id != scope.installation_id,
                PushInstallationModel.push_token == registration.token,
                PushInstallationModel.expires_at <= registration.now,
            )
            .values(push_token=None, registration_version=uuid4(), updated_at=registration.now)
        )

    @staticmethod
    async def _insert(session: AsyncSession, registration: InstallationRegistration) -> UUID | None:
        scope = registration.scope
        return await session.scalar(
            insert(PushInstallationModel)
            .values(
                environment=scope.environment,
                installation_id=scope.installation_id,
                username=scope.username,
                session_id=scope.session_id,
                platform=registration.platform,
                provider=registration.provider,
                push_token=registration.token,
                registration_version=uuid4(),
                expires_at=registration.expires_at,
                updated_at=registration.now,
            )
            .on_conflict_do_nothing(index_elements=["environment", "installation_id"])
            .returning(PushInstallationModel.registration_version)
        )
