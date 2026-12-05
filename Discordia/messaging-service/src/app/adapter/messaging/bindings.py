"""Bindings dinámicos por canal para la cola exclusiva de cada instancia.

La cola de una instancia solo se bindea a los canales que alguna conexión local necesita. El
primer interés crea el binding y el último lo elimina; así RabbitMQ no entrega eventos de canales
que ningún socket local usa.
"""

import asyncio
from uuid import UUID

from aio_pika import RobustExchange, RobustQueue
from faststream.rabbit import RabbitBroker, RabbitExchange, RabbitQueue

from app.application.errors import ChannelBindingError
from app.application.port.outbound.channel_bindings import BindingReason
from app.core.logging import get_logger

log = get_logger()


class RabbitChannelEventBindings:
    """Mantiene los bindings de la cola de la instancia contra el exchange de eventos.

    Los bindings se crean con la `RobustQueue`, así que aio-pika los restaura si el broker se
    reconecta. El lock serializa las operaciones para que dos conexiones no compitan por el
    mismo canal.
    """

    def __init__(
        self,
        broker: RabbitBroker,
        exchange: RabbitExchange,
        queue: RabbitQueue,
    ) -> None:
        self._broker = broker
        self._exchange = exchange
        self._queue = queue
        self._declared_queue: RobustQueue | None = None
        self._declared_exchange: RobustExchange | None = None
        self._counts: dict[UUID, dict[BindingReason, int]] = {}
        self._lock = asyncio.Lock()
        self._started = False

    async def start(self) -> None:
        """Declara la cola/exchange de la instancia antes de aceptar conexiones."""
        async with self._lock:
            if self._started:
                return
            self._declared_queue = await self._broker.declare_queue(self._queue)
            self._declared_exchange = await self._broker.declare_exchange(self._exchange)
            self._started = True

    async def acquire(self, channel_id: UUID, *, reason: BindingReason) -> None:
        """Registra un interés local y crea el binding si es el primero."""
        async with self._lock:
            queue, exchange = self._require_started()
            counts = self._counts.setdefault(channel_id, {"subscription": 0, "watch": 0})
            if self._total(counts) == 0:
                try:
                    await queue.bind(exchange, routing_key=str(channel_id), robust=True)
                except Exception as error:
                    self._counts.pop(channel_id, None)
                    log.warning(
                        "channel_binding_failed",
                        channel_id=str(channel_id),
                        reason=reason,
                        exc_info=True,
                    )
                    raise ChannelBindingError(
                        f"No se pudo crear el binding del canal {channel_id}"
                    ) from error
                log.debug("channel_binding_created", channel_id=str(channel_id))
            counts[reason] += 1

    async def release(self, channel_id: UUID, *, reason: BindingReason) -> None:
        """Libera un interés local y elimina el binding cuando ya no queda ninguno."""
        async with self._lock:
            queue, exchange = self._require_started()
            counts = self._counts.get(channel_id)
            if counts is None or counts[reason] == 0:
                return

            counts[reason] -= 1
            if self._total(counts) > 0:
                return

            self._counts.pop(channel_id, None)
            try:
                await queue.unbind(exchange, routing_key=str(channel_id))
            except Exception:
                # Un binding viejo solo produce eventos de más; el registry los descarta.
                log.warning(
                    "channel_binding_remove_failed",
                    channel_id=str(channel_id),
                    exc_info=True,
                )
                return
            log.debug("channel_binding_removed", channel_id=str(channel_id))

    @staticmethod
    def _total(counts: dict[BindingReason, int]) -> int:
        return counts["subscription"] + counts["watch"]

    def _require_started(self) -> tuple[RobustQueue, RobustExchange]:
        if not self._started or self._declared_queue is None or self._declared_exchange is None:
            raise RuntimeError("Los bindings de canal no están inicializados")
        return self._declared_queue, self._declared_exchange
