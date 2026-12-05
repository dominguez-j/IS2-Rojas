from app.application.model.chat_push import PushRecipient
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import PushNotification
from app.core.logging import get_logger

log = get_logger(__name__)


class SimulatedPushSender:
    async def send(
        self,
        token: str,
        notification: PushNotification,
        *,
        recipient: PushRecipient | None = None,
    ) -> None:
        if isinstance(notification, IncomingCallPush):
            log.info("push.call.simulated", call_id=str(notification.call_id))
        else:
            log.info("push.chat.simulated", message_id=str(notification.message_id))
