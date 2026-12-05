from collections.abc import Sequence
from contextlib import AbstractAsyncContextManager
from dataclasses import dataclass, field
from datetime import datetime
from typing import Protocol
from uuid import UUID

from app.application.model.chat_push import (
    ChannelMessagePush,
    DirectMessagePush,
    PushMute,
    PushRecipient,
)
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.push_installation_repository import PushProvider

type PushNotification = DirectMessagePush | ChannelMessagePush | IncomingCallPush


@dataclass(frozen=True, slots=True)
class PushDestination:
    installation_id: UUID
    version: UUID
    provider: PushProvider
    token: str = field(repr=False)
    recipient_username: str | None = None
    session_id: UUID | None = None


class UnregisteredPushToken(Exception):
    """The provider confirmed that this token can no longer receive messages."""


class ChatPushStore(Protocol):
    async def claim_delivery(
        self,
        environment: str,
        destination: PushDestination,
        notification: DirectMessagePush | ChannelMessagePush,
        now: datetime,
    ) -> bool: ...

    async def dm_tokens(
        self, environment: str, recipient: str, author: str, now: datetime
    ) -> Sequence[PushDestination]: ...

    async def channel_tokens(
        self, environment: str, readers: list[str], notification: ChannelMessagePush, now: datetime
    ) -> Sequence[PushDestination]: ...

    async def invalidate_destination(
        self, environment: str, destination: PushDestination, now: datetime
    ) -> None: ...

    async def get_scope_mute(
        self, environment: str, owner: str, scope: str, target: UUID, now: datetime
    ) -> PushMute | None: ...

    async def put_scope_mute(
        self, environment: str, owner: str, scope: str, target: UUID, mute: PushMute
    ) -> None: ...

    async def delete_scope_mute(
        self, environment: str, owner: str, scope: str, target: UUID
    ) -> None: ...

    async def put_user_mute(
        self, environment: str, owner: str, target: str, mute: PushMute
    ) -> None: ...

    async def get_user_mute(
        self, environment: str, owner: str, target: str, now: datetime
    ) -> PushMute | None: ...

    async def delete_user_mute(self, environment: str, owner: str, target: str) -> None: ...


class PushSender(Protocol):
    """Route a notification and return the provider's tracking ticket when available."""

    async def send(
        self,
        provider: PushProvider,
        token: str,
        notification: PushNotification,
        *,
        recipient: PushRecipient | None = None,
    ) -> str | None: ...


class PushTransport(Protocol):
    async def send(
        self,
        token: str,
        notification: PushNotification,
        *,
        recipient: PushRecipient | None = None,
    ) -> str | None: ...


class CallPushStore(Protocol):
    async def call_tokens(
        self, environment: str, recipient: str, now: datetime
    ) -> Sequence[PushDestination]: ...

    async def claim_call_delivery(
        self, environment: str, destination: PushDestination, call: IncomingCallPush, now: datetime
    ) -> bool: ...

    async def invalidate_destination(
        self, environment: str, destination: PushDestination, now: datetime
    ) -> None: ...


class DmBindingStore(Protocol):
    def dm_binding_plan(
        self, environment: str, now: datetime
    ) -> AbstractAsyncContextManager[tuple[set[str], set[str]]]: ...
