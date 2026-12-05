"""Cierra los WebSockets locales cuya sesión fue revocada por el Gateway."""

from asyncio import sleep
from collections.abc import Callable

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue
from pydantic import ValidationError

from app.adapter.inbound.messaging.consumer import decode_raw
from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.messaging.session_revoked_contract import SessionRevokedEvent
from app.core.logging import get_logger

log = get_logger()


class SessionRevocationConsumer:
    """Consume el fanout del Gateway y cierra los sockets locales del `sid` revocado.

    Cada instancia declara su propia cola exclusiva, así todas reciben el evento y cierran sus
    propios sockets. Una cola compartida haría que solo una réplica los cerrara.
    """

    def __init__(
        self,
        broker: RabbitBroker,
        exchange: RabbitExchange,
        queue: RabbitQueue,
        registry_provider: Callable[[], ConnectionRegistry],
    ) -> None:
        self._broker = broker
        self._exchange = exchange
        self._queue = queue
        self._registry_provider = registry_provider

    def register(self) -> None:
        @self._broker.subscriber(
            self._queue,
            self._exchange,
            ack_policy=AckPolicy.MANUAL,
            decoder=decode_raw,
            include_in_schema=False,
        )
        async def consume_session_revoked(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            event = SessionRevokedEvent.model_validate_json(body)
        except ValidationError:
            log.warning("session_revocation.discarded", reason="INVALID_CONTRACT")
            await message.ack()
            return

        try:
            registry = self._registry_provider()
            closed = await registry.revoke_session(event.session_id)
        except Exception:
            log.warning(
                "session_revocation.interrupted",
                event_id=str(event.event_id),
                session_id=str(event.session_id),
                exc_info=True,
            )
            # Se reintenta sin generar un loop cerrado ante una falla persistente.
            await sleep(2)
            await message.nack(requeue=True)
            return

        log.info(
            "session_revocation.applied",
            event_id=str(event.event_id),
            session_id=str(event.session_id),
            sockets_closed=closed,
        )
        await message.ack()
