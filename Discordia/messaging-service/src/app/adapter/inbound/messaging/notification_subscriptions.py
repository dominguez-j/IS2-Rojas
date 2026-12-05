"""Colas compartidas de origen y sus enlaces por versión."""

from collections.abc import Mapping, Sequence

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue

from app.adapter.inbound.messaging.consumer import decode_raw
from app.adapter.inbound.messaging.notification_consumer import NotificationConsumer
from app.adapter.messaging.notification_registry import NotificationGroup

NOTIFICATION_TTL_MS = 30_000


class NotificationSubscriptions:
    def __init__(
        self,
        broker: RabbitBroker,
        consumer: NotificationConsumer,
        groups: Sequence[NotificationGroup],
        exchanges: Mapping[str, RabbitExchange],
    ) -> None:
        self._broker = broker
        self._consumer = consumer
        self._groups = [
            (
                group,
                RabbitQueue(
                    group.queue, durable=True, arguments={"x-message-ttl": NOTIFICATION_TTL_MS}
                ),
                exchanges[group.source],
            )
            for group in groups
        ]

    def register(self) -> None:
        for _, queue, _ in self._groups:
            self._register_queue(queue)

    def _register_queue(self, queue: RabbitQueue) -> None:
        # Los enlaces se declaran por separado. Cada cola tiene un solo consumidor local.
        @self._broker.subscriber(
            queue,
            ack_policy=AckPolicy.MANUAL,
            decoder=decode_raw,
            no_reply=True,
            include_in_schema=False,
        )
        async def consume_notification(body: bytes, message: RabbitMessage) -> None:
            await self._consumer.process(queue.name, body, message)

    async def bind(self) -> None:
        if not self._groups:
            return
        await self._broker.connect()
        for group, queue, exchange in self._groups:
            declared_queue = await self._broker.declare_queue(queue)
            declared_exchange = await self._broker.declare_exchange(exchange)
            for routing_key in group.bindings:
                await declared_queue.bind(declared_exchange, routing_key=routing_key, robust=True)
