"""Topología del exchange de eventos de mensajería entre instancias."""

from base64 import urlsafe_b64encode
from typing import Literal
from uuid import UUID, uuid4

from faststream.rabbit import ExchangeType, RabbitExchange, RabbitQueue

from app.application.model.notification import (
    Audience,
    ChannelAudience,
    ServerAudience,
    UserAudience,
)


def message_events_exchange(name: str) -> RabbitExchange:
    """Exchange direct: cada instancia recibe solo los canales que tiene bindeados."""
    return RabbitExchange(name, type=ExchangeType.DIRECT, durable=True)


def message_routing_key(scope_id: UUID) -> str:
    """Routing key de los eventos de un canal puntual."""
    return str(scope_id)


def chat_push_exchange() -> RabbitExchange:
    return RabbitExchange("notifications.message.created.v1", type=ExchangeType.TOPIC, durable=True)


def dm_push_routing_key(recipient_username: str) -> str:
    segment = urlsafe_b64encode(recipient_username.encode("utf-8")).decode("ascii").rstrip("=")
    return f"message.notification.dm.{segment}.v1"


def channel_push_routing_key(server_id: UUID, channel_id: UUID) -> str:
    return f"message.notification.server.{server_id}.canal.{channel_id}.v1"


def dm_user_routing_key(username: str) -> str:
    """Routing key de los DMs dirigidos a un usuario conectado."""
    return f"dm.user.{username.strip().lower()}"


def mention_user_routing_key(username: str) -> str:
    """Las menciones reutilizan el binding por usuario que ya mantienen los DMs."""
    return dm_user_routing_key(username)


def server_routing_key(server_id: UUID) -> str:
    return f"server.{server_id}"


def audience_routing_key(audience: Audience) -> str:
    match audience:
        case UserAudience(username=username):
            return dm_user_routing_key(username)
        case ChannelAudience(channel_id=channel_id):
            return message_routing_key(channel_id)
        case ServerAudience(server_id=server_id):
            return server_routing_key(server_id)


def instance_event_queue(
    purpose: Literal["events", "session-revoked", "server-access"],
    routing_key: str = "",
) -> RabbitQueue:
    """Cola exclusiva y auto-delete con nombre propio por consumidor e instancia.

    FastStream reutiliza declaraciones equivalentes en el mismo broker. El nombre
    distingue los consumidores incluso cuando comparten el resto de la configuración.
    """
    return RabbitQueue(
        f"messaging.instance.{purpose}.{uuid4().hex}",
        exclusive=True,
        auto_delete=True,
        routing_key=routing_key,
    )


def session_revoked_exchange(name: str) -> RabbitExchange:
    """Exchange fanout de revocaciones de sesión que publica el Gateway.

    Todas las réplicas de Messaging reciben una copia: cada una debe cerrar sus propios sockets.
    """
    return RabbitExchange(name, type=ExchangeType.FANOUT, durable=True)


MODERATION_MESSAGE_DELETED_ROUTING_KEY = "message.deleted"


def moderation_events_exchange(name: str) -> RabbitExchange:
    """Exchange topic de eventos de moderación que consume Server Service."""
    return RabbitExchange(name, type=ExchangeType.TOPIC, durable=True)


def server_events_exchange(name: str) -> RabbitExchange:
    """Exchange topic de los eventos de dominio emitidos por Server Service."""
    return RabbitExchange(name, type=ExchangeType.TOPIC, durable=True)


def channel_deleted_queue(name: str, routing_key: str) -> RabbitQueue:
    """Cola durable que retiene los borrados de canal hasta que Messaging los purgue."""
    return RabbitQueue(name, durable=True, routing_key=routing_key)


def authorization_changed_queue(name: str, routing_key: str) -> RabbitQueue:
    """Cola durable de avisos de autorización; todas las réplicas la comparten."""
    return RabbitQueue(name, durable=True, routing_key=routing_key)


ATTACHMENT_CONFIRMED_ROUTE = "message.attachment.upload.confirmed.v1"


def attachment_upload_exchange() -> RabbitExchange:
    return RabbitExchange("message.attachment-upload.v1", type=ExchangeType.DIRECT, durable=True)


def attachment_confirmation_queue() -> RabbitQueue:
    return RabbitQueue(
        "messaging.attachment-upload.confirmed.v1",
        durable=True,
        routing_key=ATTACHMENT_CONFIRMED_ROUTE,
    )
