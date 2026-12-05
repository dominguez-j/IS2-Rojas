"""Bindings de servidor de la cola de audiencia de una réplica."""

import asyncio
from uuid import UUID

from aio_pika import RobustExchange, RobustQueue
from faststream.rabbit import RabbitBroker, RabbitExchange, RabbitQueue

from app.adapter.messaging.topology import server_routing_key
from app.application.errors import ServerWatchUnavailableError
from app.core.logging import get_logger

log = get_logger()


class RabbitServerWatchBindings:
    def __init__(self, broker: RabbitBroker, queue: RabbitQueue, exchange: RabbitExchange) -> None:
        self._broker = broker
        self._queue_definition = queue
        self._exchange_definition = exchange
        self._queue: RobustQueue | None = None
        self._exchange: RobustExchange | None = None
        self._counts: dict[UUID, int] = {}
        self._lock = asyncio.Lock()

    async def start(self) -> None:
        self._queue = await self._broker.declare_queue(self._queue_definition)
        self._exchange = await self._broker.declare_exchange(self._exchange_definition)

    async def acquire(self, server_id: UUID) -> None:
        async with self._lock:
            if self._queue is None or self._exchange is None:
                raise ServerWatchUnavailableError("La observación de servidores no está disponible")
            count = self._counts.get(server_id, 0)
            if count == 0:
                try:
                    await self._queue.bind(
                        self._exchange, routing_key=server_routing_key(server_id), robust=True
                    )
                except Exception as error:
                    raise ServerWatchUnavailableError(
                        "No se pudo activar la observación del servidor"
                    ) from error
            self._counts[server_id] = count + 1

    async def release(self, server_id: UUID) -> None:
        async with self._lock:
            count = self._counts.get(server_id, 0)
            if count == 0 or self._queue is None or self._exchange is None:
                return
            if count > 1:
                self._counts[server_id] = count - 1
                return
            self._counts.pop(server_id)
            try:
                await self._queue.unbind(self._exchange, routing_key=server_routing_key(server_id))
            except Exception:
                log.warning("server_watch_unbind_failed", server_id=str(server_id), exc_info=True)
