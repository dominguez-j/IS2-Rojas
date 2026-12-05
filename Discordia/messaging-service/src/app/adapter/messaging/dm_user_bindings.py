"""Bindings por username para entregar DMs solo a las instancias interesadas.

Cada instancia mantiene un binding por cada usuario con al menos una conexión local. El primer
interés crea el binding y el último lo elimina, así RabbitMQ no entrega DMs a instancias donde no
hay ningún participante conectado.
"""

import asyncio

from aio_pika import RobustExchange, RobustQueue
from faststream.rabbit import RabbitBroker, RabbitExchange, RabbitQueue

from app.adapter.messaging.topology import dm_user_routing_key
from app.application.errors import DmBindingError
from app.core.logging import get_logger

log = get_logger()


class RabbitDmUserEventBindings:
    """Mantiene los bindings de usuario de la cola exclusiva de la instancia."""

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
        self._counts: dict[str, int] = {}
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

    async def acquire(self, username: str) -> None:
        """Registra una conexión local y crea el binding si es la primera."""
        key = username.strip().lower()
        async with self._lock:
            queue, exchange = self._require_started()
            count = self._counts.get(key, 0)
            if count == 0:
                try:
                    await queue.bind(
                        exchange,
                        routing_key=dm_user_routing_key(key),
                        robust=True,
                    )
                except Exception as error:
                    log.warning(
                        "dm_user_binding_failed",
                        username=key,
                        exc_info=True,
                    )
                    raise DmBindingError(f"No se pudo crear el binding de DM para {key}") from error
                log.debug("dm_user_binding_created", username=key)
            self._counts[key] = count + 1

    async def release(self, username: str) -> None:
        """Libera una conexión local y elimina el binding cuando ya no queda ninguna."""
        key = username.strip().lower()
        async with self._lock:
            queue, exchange = self._require_started()
            count = self._counts.get(key, 0)
            if count == 0:
                return

            if count > 1:
                self._counts[key] = count - 1
                return

            self._counts.pop(key, None)
            try:
                await queue.unbind(exchange, routing_key=dm_user_routing_key(key))
            except Exception:
                # Un binding viejo solo produce eventos de más; el registry los descarta.
                log.warning(
                    "dm_user_binding_remove_failed",
                    username=key,
                    exc_info=True,
                )
                return
            log.debug("dm_user_binding_removed", username=key)

    def _require_started(self) -> tuple[RobustQueue, RobustExchange]:
        if not self._started or self._declared_queue is None or self._declared_exchange is None:
            raise RuntimeError("Los bindings de DM no están inicializados")
        return self._declared_queue, self._declared_exchange
