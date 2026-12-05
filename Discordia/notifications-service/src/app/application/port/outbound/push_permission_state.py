from dataclasses import dataclass
from typing import Literal, Protocol
from uuid import UUID

from app.application.model.chat_push import ChannelMessagePush


@dataclass(frozen=True, slots=True)
class PermissionScope:
    kind: Literal["readers", "memberships"]
    owner: str
    subject: str = ""

    @classmethod
    def channel(cls, server: UUID, channel: UUID) -> "PermissionScope":
        return cls("readers", str(server), str(channel))

    @classmethod
    def memberships(cls, username: str) -> "PermissionScope":
        return cls("memberships", username)


@dataclass(frozen=True, slots=True)
class AuthorizationChange:
    event_id: UUID | None
    server_id: UUID
    channel_ids: tuple[UUID, ...]
    membership_users: tuple[str, ...]


@dataclass(frozen=True, slots=True)
class PermissionChange:
    change: AuthorizationChange
    generation: int
    minimum_revisions: dict[str, int]
    reader_revision: int


@dataclass(frozen=True, slots=True)
class PermissionRequest:
    scope: PermissionScope
    request_id: UUID
    cursor: str | None
    epoch: int = 1


@dataclass(frozen=True, slots=True)
class PermissionLookup:
    snapshot: tuple[str, ...] | None = None
    request: PermissionRequest | None = None
    pending: tuple[ChannelMessagePush, ...] = ()


class PermissionStateUnavailable(Exception):
    """The durable state could not be read or committed."""


class PushPermissionState(Protocol):
    async def current(self, scope: PermissionScope) -> tuple[str, ...] | None: ...

    async def admit(
        self,
        scope: PermissionScope,
        event: ChannelMessagePush | None = None,
    ) -> PermissionLookup: ...

    async def resolve(
        self,
        scope: PermissionScope,
        request_id: UUID,
        items: list[str] | None,
        cursor: str | None = None,
        revision: int | None = None,
        epoch: int = 1,
    ) -> PermissionLookup: ...

    async def accept(self, event: PermissionChange) -> tuple[str, ...]: ...

    async def apply_authorization_change(self, change: AuthorizationChange) -> bool: ...

    async def published(self, request: PermissionRequest) -> None: ...

    async def delivered(
        self, scope: PermissionScope, request_id: UUID, message_id: UUID
    ) -> None: ...
