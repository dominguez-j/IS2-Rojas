from datetime import UTC, datetime

from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue

from app.adapter.inbound.messaging.chat_push import dm_push_key
from app.application.port.outbound.chat_push import DmBindingStore
from app.core.logging import get_logger

log = get_logger(__name__)

CHAT_PUSH_EXCHANGE = RabbitExchange(
    "notifications.message.created.v1", type=ExchangeType.TOPIC, durable=True
)
DM_PUSH_QUEUE = RabbitQueue("notifications.message.created.dm.v1", durable=True)
SERVER_PUSH_QUEUE = RabbitQueue("notifications.message.created.server.v1", durable=True)


class ChatPushBindings:
    def __init__(self, broker: RabbitBroker, store: DmBindingStore, environment: str) -> None:
        self._broker = broker
        self._store = store
        self._environment = environment

    async def reconcile(self) -> None:
        async with self._store.dm_binding_plan(self._environment, datetime.now(UTC)) as plan:
            desired, obsolete = plan
            if not desired and not obsolete:
                return
            queue = await self._broker.declare_queue(DM_PUSH_QUEUE)
            for username in sorted(desired):
                await queue.bind(
                    CHAT_PUSH_EXCHANGE.name, dm_push_key(username), timeout=2, robust=False
                )
            for username in sorted(obsolete):
                await queue.unbind(CHAT_PUSH_EXCHANGE.name, dm_push_key(username), timeout=2)
