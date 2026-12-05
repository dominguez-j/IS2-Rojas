from collections.abc import Awaitable, Callable
from datetime import UTC, datetime
from uuid import UUID

from app.application.model.chat_push import PushRecipient
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import CallPushStore, PushSender, UnregisteredPushToken
from app.application.port.outbound.expo_receipts import ExpoReceiptStore
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable
from app.application.service.expo_receipts import new_expo_receipt_task
from app.core.logging import get_logger

log = get_logger(__name__)


class SendIncomingCallPush:
    def __init__(
        self,
        store: CallPushStore,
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

    async def execute(self, call: IncomingCallPush) -> None:
        now = self._clock()
        if call.expires_at <= now or call.caller == call.recipient_username:
            return
        recipient = PushRecipient(call.recipient_username, self._environment)
        destinations = await self._store.call_tokens(self._environment, recipient.username, now)
        for destination in destinations:
            now = self._clock()
            if call.expires_at <= now:
                break
            if not await self._store.claim_call_delivery(self._environment, destination, call, now):
                continue
            if call.expires_at <= self._clock():
                break
            try:
                ticket = await self._sender.send(
                    destination.provider, destination.token, call, recipient=recipient
                )
            except UnregisteredPushToken:
                try:
                    await self._store.invalidate_destination(
                        self._environment, destination, self._clock()
                    )
                except InstallationStoreUnavailable:
                    log.warning("push.call.invalidation_failed", call_id=str(call.call_id))
            except Exception as error:
                log.warning(
                    "push.call.send_failed",
                    call_id=str(call.call_id),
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
                            "push.expo.receipt_persistence_failed", call_id=str(call.call_id)
                        )
