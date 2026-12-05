from collections.abc import Callable
from datetime import UTC, datetime, timedelta
from uuid import UUID

from app.application.port.outbound.push_installation_repository import (
    InstallationLease,
    InstallationRegistration,
    InstallationScope,
    LinkedInstallationScope,
    PushAssociationRepository,
    PushInstallationRepository,
    PushPlatform,
    PushProvider,
    PushTransportRegistration,
)


class LinkedPushInstallations:
    def __init__(
        self,
        repository: PushAssociationRepository,
        environment: str,
        lease: timedelta,
        clock: Callable[[], datetime],
        bindings_changed: Callable[[], None],
    ) -> None:
        self._repository = repository
        self._environment = environment
        self._lease = lease
        self._clock = clock
        self._bindings_changed = bindings_changed

    def scope(
        self, destination_id: UUID, username: str, session_id: UUID, gateway_installation_id: UUID
    ) -> LinkedInstallationScope:
        return LinkedInstallationScope(
            self._environment, destination_id, username, session_id, gateway_installation_id
        )

    async def get_transport(self, scope: LinkedInstallationScope) -> UUID:
        return await self._repository.get_transport(scope)

    async def put_transport(
        self,
        scope: LinkedInstallationScope,
        platform: PushPlatform,
        provider: PushProvider,
        token: str,
        generation: UUID | None,
    ) -> UUID:
        version = await self._repository.put_transport(
            PushTransportRegistration(scope, platform, provider, token, generation, self._clock())
        )
        if version != generation:
            self._bindings_changed()
        return version

    async def get_association(self, scope: LinkedInstallationScope) -> InstallationLease:
        return await self._repository.get_association(scope, self._clock())

    async def renew_association(
        self, scope: LinkedInstallationScope, version: UUID | None
    ) -> InstallationLease:
        now = self._clock()
        lease = await self._repository.renew_association(scope, version, now, now + self._lease)
        if lease.version != version:
            self._bindings_changed()
        return lease

    async def set_paused(self, scope: LinkedInstallationScope, version: UUID, paused: bool) -> UUID:
        updated = await self._repository.set_association_paused(
            scope, version, paused, self._clock()
        )
        if updated != version:
            self._bindings_changed()
        return updated

    async def remove(self, scope: LinkedInstallationScope, version: UUID) -> UUID:
        updated = await self._repository.remove_association(scope, version, self._clock())
        if updated != version:
            self._bindings_changed()
        return updated


class PushInstallations:
    def __init__(
        self,
        repository: PushInstallationRepository,
        environment: str,
        lease: timedelta,
        *,
        clock: Callable[[], datetime] | None = None,
        bindings_changed: Callable[[], None] = lambda: None,
        associations: PushAssociationRepository | None = None,
    ) -> None:
        self._repository = repository
        self._environment = environment
        self._lease = lease
        self._bindings_changed = bindings_changed
        self._clock = clock or (lambda: datetime.now(UTC))
        self.linked = (
            LinkedPushInstallations(associations, environment, lease, self._clock, bindings_changed)
            if associations is not None
            else None
        )

    async def register(
        self,
        installation_id: UUID,
        username: str,
        session_id: UUID,
        platform: PushPlatform,
        token: str,
        expected_version: UUID | None,
        *,
        provider: PushProvider = "expo",
    ) -> UUID:
        now = self._clock()
        version = await self._repository.register(
            InstallationRegistration(
                InstallationScope(self._environment, installation_id, username, session_id),
                platform,
                token,
                expected_version,
                now,
                now + self._lease,
                provider,
            )
        )
        if version != expected_version:
            self._bindings_changed()
        return version

    async def get_lease(
        self, installation_id: UUID, username: str, session_id: UUID
    ) -> InstallationLease:
        return await self._repository.get_lease(
            InstallationScope(self._environment, installation_id, username, session_id),
            self._clock(),
        )

    async def set_paused(
        self,
        installation_id: UUID,
        username: str,
        session_id: UUID,
        expected_version: UUID,
        paused: bool,
    ) -> UUID:
        version = await self._repository.set_paused(
            InstallationScope(self._environment, installation_id, username, session_id),
            expected_version,
            paused,
            self._clock(),
        )
        if version != expected_version:
            self._bindings_changed()
        return version

    async def unregister(
        self, installation_id: UUID, username: str, session_id: UUID, expected_version: UUID
    ) -> UUID:
        version = await self._repository.unregister(
            InstallationScope(self._environment, installation_id, username, session_id),
            expected_version,
            self._clock(),
        )
        if version != expected_version:
            self._bindings_changed()
        return version

    async def revoke_session(self, session_id: UUID, occurred_at: datetime) -> int | None:
        affected = await self._repository.revoke_session(self._environment, session_id, occurred_at)
        if affected:
            self._bindings_changed()
        return affected
