from dataclasses import dataclass

from faststream.rabbit import ExchangeType, RabbitExchange, RabbitQueue

from app.application.retry_policy import RetryPolicy
from app.core.config import Settings


@dataclass(frozen=True, slots=True)
class EmailTopology:
    exchange: RabbitExchange
    queue: RabbitQueue
    retry_queues: dict[int, RabbitQueue]


def email_topology(settings: Settings, retry_policy: RetryPolicy) -> EmailTopology:
    exchange = RabbitExchange(
        settings.notifications_exchange,
        type=ExchangeType.TOPIC,
        durable=True,
    )
    queue = RabbitQueue(
        settings.email_queue,
        routing_key=settings.email_routing_key,
        durable=True,
        arguments={"x-queue-type": "quorum", "x-delivery-limit": 5},
    )
    retry_queues = {
        delay: RabbitQueue(
            f"{settings.email_queue}.retry.{delay}s",
            durable=True,
            arguments={
                "x-queue-type": "quorum",
                "x-message-ttl": delay * 1000,
                "x-dead-letter-exchange": settings.notifications_exchange,
                "x-dead-letter-routing-key": settings.email_routing_key,
                "x-dead-letter-strategy": "at-least-once",
                "x-overflow": "reject-publish",
            },
        )
        for delay in retry_policy.delays_seconds
    }
    return EmailTopology(exchange, queue, retry_queues)


@dataclass(frozen=True, slots=True)
class SessionRevocationTopology:
    exchange: RabbitExchange
    queue: RabbitQueue
    confirmation_exchange: RabbitExchange


def session_revocation_topology(settings: Settings) -> SessionRevocationTopology:
    return SessionRevocationTopology(
        exchange=RabbitExchange(
            settings.session_revoked_exchange, type=ExchangeType.FANOUT, durable=True
        ),
        queue=RabbitQueue(settings.session_revoked_queue, durable=True),
        confirmation_exchange=RabbitExchange(
            settings.session_revoked_ns_confirmation_exchange,
            type=ExchangeType.DIRECT,
            durable=True,
        ),
    )
