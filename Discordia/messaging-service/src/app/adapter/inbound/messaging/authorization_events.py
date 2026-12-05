"""Consume los avisos de cambio de autorización emitidos por Server Service."""

from asyncio import sleep
from collections.abc import Callable

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue
from pydantic import ValidationError

from app.adapter.inbound.messaging.consumer import decode_raw
from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.messaging.authorization_events_contract import AuthorizationChangedEvent
from app.application.port.outbound.channel_access_cache import ChannelAccessCache
from app.core.logging import get_logger

log = get_logger()

# Razones por las que el usuario deja de ser miembro del servidor: sus sockets abiertos tienen
# que dejar de recibir lo que pasa ahí.
MEMBERSHIP_LOST_REASONS = frozenset({"member_banned", "member_kicked", "member_left"})


class AuthorizationEventConsumer:
    """Invalida las revisiones de canal y usuario afectadas por un cambio de autorización.

    El evento es una pista, no una decisión de permisos. Si Redis falla, se descarta y el TTL de
    la caché acota la inconsistencia; nunca se bloquea el consumo del resto de eventos.
    """

    def __init__(
        self,
        broker: RabbitBroker,
        exchange: RabbitExchange,
        queue: RabbitQueue,
        cache_provider: Callable[[], ChannelAccessCache | None],
    ) -> None:
        self._broker = broker
        self._exchange = exchange
        self._queue = queue
        self._cache_provider = cache_provider

    def register(self) -> None:
        @self._broker.subscriber(
            self._queue,
            self._exchange,
            ack_policy=AckPolicy.MANUAL,
            decoder=decode_raw,
            include_in_schema=False,
        )
        async def consume_authorization_event(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            event = AuthorizationChangedEvent.model_validate_json(body)
        except ValidationError:
            log.warning(
                "authorization_event_discarded",
                message_id=message.message_id,
                reason="INVALID_CONTRACT",
            )
            await message.ack()
            return

        cache = self._cache_provider()
        if cache is None:
            log.info(
                "authorization_event_without_cache",
                message_id=message.message_id,
                server_id=str(event.server_id),
            )
            await message.ack()
            return

        try:
            for channel_id in event.channel_ids:
                await cache.invalidate_channel(channel_id)
            for username in event.usernames:
                await cache.invalidate_user(username)
        except Exception:
            log.warning(
                "authorization_cache_invalidation_failed",
                message_id=message.message_id,
                server_id=str(event.server_id),
                reason=event.reason,
                exc_info=True,
            )
            await message.ack()
            return

        log.info(
            "authorization_cache_invalidated",
            message_id=message.message_id,
            server_id=str(event.server_id),
            channels=len(event.channel_ids),
            users=len(event.usernames),
            reason=event.reason,
        )
        await message.ack()


class ServerAccessRevocationConsumer:
    """Corta lo que reciben los sockets abiertos de quien deja de ser miembro de un servidor.

    Invalidar la caché solo afecta a las operaciones futuras: un socket ya suscrito seguía
    recibiendo los mensajes del canal y la actividad del servidor después de un baneo. Cada
    instancia declara su propia cola exclusiva sobre el mismo evento, así todas cortan sus propios
    sockets; con la cola compartida de la caché solo una réplica se enteraría.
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
        async def consume_server_access_revoked(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            event = AuthorizationChangedEvent.model_validate_json(body)
        except ValidationError:
            log.warning(
                "server_access_revocation_discarded",
                message_id=message.message_id,
                reason="INVALID_CONTRACT",
            )
            await message.ack()
            return

        if event.reason not in MEMBERSHIP_LOST_REASONS or not event.usernames:
            await message.ack()
            return

        try:
            registry = self._registry_provider()
            affected = 0
            for username in event.usernames:
                affected += await registry.revoke_server_access(username, event.server_id)
        except Exception:
            log.warning(
                "server_access_revocation_interrupted",
                message_id=message.message_id,
                server_id=str(event.server_id),
                reason=event.reason,
                exc_info=True,
            )
            # Se reintenta sin generar un loop cerrado ante una falla persistente.
            await sleep(2)
            await message.nack(requeue=True)
            return

        log.info(
            "server_access_revoked",
            message_id=message.message_id,
            server_id=str(event.server_id),
            reason=event.reason,
            users=len(event.usernames),
            sockets=affected,
        )
        await message.ack()
