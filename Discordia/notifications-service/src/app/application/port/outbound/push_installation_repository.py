from dataclasses import dataclass, field
from datetime import datetime
from typing import Literal, Protocol
from uuid import UUID

PushPlatform = Literal["android", "ios", "web"]
PushProvider = Literal["expo", "webpush"]


class InstallationConflict(Exception):
    """The write precondition no longer matches the installation."""


class InstallationTokenConflict(InstallationConflict):
    """The token is active on another installation in this environment."""


class InstallationSessionRevoked(Exception):
    """A persisted revocation prevents a delayed registration for this session."""


class InstallationStoreUnavailable(Exception):
    """The installation database could not complete the operation."""


class LegacyInstallationDisabled(Exception):
    """The environment uses the linked push registration contract."""


class InstallationNotFound(Exception):
    """The installation belongs to another account or session."""


@dataclass(frozen=True, slots=True)
class InstallationScope:
    environment: str
    installation_id: UUID
    username: str
    session_id: UUID


@dataclass(frozen=True, slots=True)
class LinkedInstallationScope(InstallationScope):
    gateway_installation_id: UUID


@dataclass(frozen=True, slots=True)
class InstallationRegistration:
    scope: InstallationScope
    platform: PushPlatform
    token: str = field(repr=False)
    expected_version: UUID | None
    now: datetime
    expires_at: datetime
    provider: PushProvider = "expo"


@dataclass(frozen=True, slots=True)
class InstallationLease:
    version: UUID
    expires_at: datetime
    paused: bool
    active: bool


@dataclass(frozen=True, slots=True)
class PushDestinationRotation:
    environment: str
    destination_id: UUID
    gateway_installation_id: UUID
    expected_generation: UUID
    token: str = field(repr=False)
    now: datetime


@dataclass(frozen=True, slots=True)
class PushTransportRegistration:
    scope: LinkedInstallationScope
    platform: PushPlatform
    provider: PushProvider
    token: str = field(repr=False)
    expected_generation: UUID | None
    now: datetime


class PushAssociationRepository(Protocol):
    async def get_transport(self, scope: LinkedInstallationScope) -> UUID: ...

    async def put_transport(self, registration: PushTransportRegistration) -> UUID: ...

    async def get_association(
        self, scope: LinkedInstallationScope, now: datetime
    ) -> InstallationLease: ...

    async def renew_association(
        self,
        scope: LinkedInstallationScope,
        expected_version: UUID | None,
        now: datetime,
        expires_at: datetime,
    ) -> InstallationLease: ...

    async def set_association_paused(
        self, scope: LinkedInstallationScope, expected_version: UUID, paused: bool, now: datetime
    ) -> UUID: ...

    async def remove_association(
        self, scope: LinkedInstallationScope, expected_version: UUID, now: datetime
    ) -> UUID: ...


class PushInstallationRepository(Protocol):
    async def get_lease(self, scope: InstallationScope, now: datetime) -> InstallationLease: ...

    async def set_paused(
        self, scope: InstallationScope, expected_version: UUID, paused: bool, now: datetime
    ) -> UUID: ...

    async def active_session_ids(
        self, environment: str, now: datetime, after: UUID | None, limit: int
    ) -> list[UUID]: ...

    async def register(self, registration: InstallationRegistration) -> UUID: ...

    async def unregister(
        self, scope: InstallationScope, expected_version: UUID, now: datetime
    ) -> UUID: ...

    async def revoke_session(
        self, environment: str, session_id: UUID, occurred_at: datetime
    ) -> int | None: ...
