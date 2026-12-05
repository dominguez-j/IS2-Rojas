from app.application.model.chat_push import PushRecipient
from app.application.port.outbound.chat_push import PushNotification, PushTransport
from app.application.port.outbound.push_installation_repository import PushProvider


class UnsupportedPushProvider(Exception):
    pass


class RoutingPushSender:
    def __init__(self, transports: dict[PushProvider, PushTransport]) -> None:
        self._transports = transports

    async def send(
        self,
        provider: PushProvider,
        token: str,
        notification: PushNotification,
        *,
        recipient: PushRecipient | None = None,
    ) -> str | None:
        transport = self._transports.get(provider)
        if transport is None:
            raise UnsupportedPushProvider(provider)
        if recipient is None:
            return await transport.send(token, notification)
        return await transport.send(token, notification, recipient=recipient)
