import re
from collections.abc import Awaitable, Callable, Sequence
from datetime import UTC, datetime, timedelta
from uuid import UUID

from app.application.model.chat_push import (
    ChannelMessagePush,
    DirectMessagePush,
    PushMute,
    PushRecipient,
)
from app.application.port.outbound.chat_push import (
    ChatPushStore,
    PushDestination,
    PushSender,
    UnregisteredPushToken,
)
from app.application.port.outbound.expo_receipts import ExpoReceiptStore
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable
from app.application.service.expo_receipts import new_expo_receipt_task
from app.core.logging import get_logger

log = get_logger(__name__)

_DURATION = re.compile(r"([0-7])d([0-9]{1,2})h([0-9]{1,2})m")


def mute_duration(raw: str) -> timedelta | None:
    if raw == "":
        return None
    match = _DURATION.fullmatch(raw)
    if match is None:
        raise ValueError("Duración inválida")
    days, hours, minutes = map(int, match.groups())
    duration = timedelta(days=days, hours=hours, minutes=minutes)
    if hours > 23 or minutes > 59 or not timedelta(0) < duration <= timedelta(days=7):
        raise ValueError("Duración inválida")
    return duration


class SendChatPush:
    def __init__(
        self,
        store: ChatPushStore,
        sender: PushSender,
        environment: str,
        *,
        clock: Callable[[], datetime] | None = None,
        receipt_store: ExpoReceiptStore | None = None,
        dispatch_receipt: Callable[[UUID], Awaitable[object]] | None = None,
    ) -> None:
        self._store = store
        self._sender = sender
        self._environment = environment
        self._clock = clock or (lambda: datetime.now(UTC))
        self._receipt_store = receipt_store
        self._dispatch_receipt = dispatch_receipt

    async def execute(self, notification: DirectMessagePush) -> None:
        tokens = await self._store.dm_tokens(
            self._environment,
            notification.recipient_username,
            notification.author_username,
            self._clock(),
        )
        await self._send(tokens, notification)

    async def execute_channel(self, notification: ChannelMessagePush, readers: list[str]) -> None:
        recipients = [user for user in readers if user != notification.author_username]
        if recipients:
            tokens = await self._store.channel_tokens(
                self._environment, recipients, notification, self._clock()
            )
            await self._send(tokens, notification)

    async def _send(
        self,
        destinations: Sequence[PushDestination],
        notification: DirectMessagePush | ChannelMessagePush,
    ) -> None:
        for destination in destinations:
            recipient = None
            if destination.recipient_username is not None:
                if not await self._store.claim_delivery(
                    self._environment, destination, notification, self._clock()
                ):
                    continue
                recipient = PushRecipient(destination.recipient_username, self._environment)
            try:
                if recipient is None:
                    ticket = await self._sender.send(
                        destination.provider, destination.token, notification
                    )
                else:
                    ticket = await self._sender.send(
                        destination.provider, destination.token, notification, recipient=recipient
                    )
            except UnregisteredPushToken:
                try:
                    await self._store.invalidate_destination(
                        self._environment, destination, self._clock()
                    )
                except InstallationStoreUnavailable:
                    log.warning(
                        "push.chat.invalidation_failed", message_id=str(notification.message_id)
                    )
            except Exception as error:
                log.warning(
                    "push.chat.send_failed",
                    message_id=str(notification.message_id),
                    error_type=type(error).__name__,
                )
            else:
                if self._receipt_store is not None and destination.provider == "expo" and ticket:
                    try:
                        task_id = await self._receipt_store.stage(
                            new_expo_receipt_task(
                                ticket,
                                destination.installation_id,
                                destination.version,
                                self._clock(),
                            )
                        )
                        if task_id is not None and self._dispatch_receipt is not None:
                            await self._dispatch_receipt(task_id)
                    except InstallationStoreUnavailable:
                        log.warning(
                            "push.expo.receipt_persistence_failed",
                            message_id=str(notification.message_id),
                        )

    async def channel_mute(self, owner: str, scope: str, target: UUID) -> PushMute | None:
        return await self._store.get_scope_mute(
            self._environment, owner, scope, target, self._clock()
        )

    async def mute_channel_scope(
        self,
        owner: str,
        scope: str,
        target: UUID,
        duration: timedelta | None,
    ) -> PushMute:
        mute = PushMute(self._clock() + duration if duration is not None else None)
        await self._store.put_scope_mute(self._environment, owner, scope, target, mute)
        return mute

    async def unmute_channel_scope(self, owner: str, scope: str, target: UUID) -> None:
        await self._store.delete_scope_mute(self._environment, owner, scope, target)

    async def mute_user(self, owner: str, target: str, duration: timedelta | None) -> PushMute:
        mute = PushMute(self._clock() + duration if duration is not None else None)
        await self._store.put_user_mute(self._environment, owner, target, mute)
        return mute

    async def user_mute(self, owner: str, target: str) -> PushMute | None:
        return await self._store.get_user_mute(self._environment, owner, target, self._clock())

    async def unmute_user(self, owner: str, target: str) -> None:
        await self._store.delete_user_mute(self._environment, owner, target)
