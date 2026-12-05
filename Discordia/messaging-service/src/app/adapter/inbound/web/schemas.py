"""Esquemas Pydantic del contrato HTTP y respuestas Problem Details (RFC 9457)."""

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

PROBLEM_CONTENT_TYPE = "application/problem+json"


class ProblemDetail(BaseModel):
    """Cuerpo de error RFC 9457 devuelto por los endpoints REST."""

    type: str
    title: str
    status: int
    detail: str
    instance: str


class MentionTokenPayload(BaseModel):
    """Mención reconocida dentro de un mensaje."""

    kind: str
    target: str


class MessageAttachmentPayload(BaseModel):
    upload_id: UUID = Field(alias="uploadId")
    status: Literal["pending", "confirmed"]


class MessagePayload(BaseModel):
    """Mensaje tal como lo expone el historial REST."""

    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    seq: int
    change_seq: int | None = Field(default=None, alias="changeSeq")
    channel_id: UUID = Field(alias="channelId")
    author: str
    content: str
    created_at: datetime = Field(alias="createdAt")
    edited_at: datetime | None = Field(default=None, alias="editedAt")
    mentions: list[MentionTokenPayload] = Field(default_factory=list)
    reactions: list[dict[str, object]] = Field(default_factory=list)
    attachment: MessageAttachmentPayload | None = Field(
        default=None, exclude_if=lambda value: value is None
    )


class HistoryPage(BaseModel):
    """Página de historial con cursores exclusivos hacia atrás y hacia adelante."""

    model_config = ConfigDict(populate_by_name=True)

    items: list[MessagePayload]
    next_before: int | None = Field(alias="nextBefore")
    next_after: int | None = Field(alias="nextAfter")
    next_change_seq: int | None = Field(default=None, alias="nextChangeSeq")


class MessageSearchPage(BaseModel):
    """Resultados de búsqueda, del más reciente al más viejo."""

    items: list[MessagePayload]
    total: int


class DmMessagePayload(BaseModel):
    """Mensaje de una conversación directa."""

    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    seq: int
    conversation_id: UUID = Field(alias="conversationId")
    author: str
    content: str
    created_at: datetime = Field(alias="createdAt")
    edited_at: datetime | None = Field(default=None, alias="editedAt")
    attachment: MessageAttachmentPayload | None = Field(
        default=None, exclude_if=lambda value: value is None
    )


class DmHistoryPage(BaseModel):
    """Página de historial de una conversación directa."""

    model_config = ConfigDict(populate_by_name=True)

    items: list[DmMessagePayload]
    next_before: int | None = Field(alias="nextBefore")
    next_after: int | None = Field(alias="nextAfter")


class DmConversationPayload(BaseModel):
    """Conversación del listado del usuario."""

    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    participant_username: str = Field(alias="participantUsername")
    last_message: DmMessagePayload | None = Field(default=None, alias="lastMessage")
    last_seq: int = Field(alias="lastSeq")
    last_read_seq: int = Field(alias="lastReadSeq")
    has_unread: bool = Field(alias="hasUnread")
    unread_count: int = Field(alias="unreadCount")


class DmConversationList(BaseModel):
    items: list[DmConversationPayload]


class ChannelReadStatePayload(BaseModel):
    """Posición de lectura del usuario en un canal que ve."""

    model_config = ConfigDict(populate_by_name=True)

    channel_id: UUID = Field(alias="channelId")
    server_id: UUID = Field(alias="serverId")
    last_seq: int = Field(alias="lastSeq", description="Último mensaje de otro autor; 0 si no hay")
    last_read_seq: int = Field(alias="lastReadSeq", description="Último mensaje leído; 0 si no hay")
    has_unread: bool = Field(alias="hasUnread")
    has_mention: bool = Field(
        default=False,
        alias="hasMention",
        description="Tiene una mención vigente posterior a la posición de lectura",
    )
    mention_count: int = Field(
        default=0,
        alias="mentionCount",
        description="Cantidad de mensajes con mención sin leer",
    )


class ReadStateList(BaseModel):
    """Posiciones de lectura de todos los canales de texto que el usuario ve."""

    items: list[ChannelReadStatePayload]


class ReadStateUpdate(BaseModel):
    """Marca el canal como leído hasta `lastReadSeq` (se acota al último mensaje del canal)."""

    model_config = ConfigDict(populate_by_name=True)

    last_read_seq: int = Field(alias="lastReadSeq", ge=0)


class InvestigationActivityItem(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    channel_id: UUID = Field(alias="channelId")
    author: str
    created_at: datetime = Field(alias="createdAt")


class InvestigationActivityResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    total_messages: int = Field(alias="totalMessages")
    last_message_at: datetime | None = Field(alias="lastMessageAt")
    recent: list[InvestigationActivityItem]


def _problem(description: str) -> dict[str, object]:
    return {
        "description": description,
        "content": {
            PROBLEM_CONTENT_TYPE: {
                "schema": {"$ref": "#/components/schemas/ProblemDetail"},
            }
        },
    }


MALFORMED_BODY_RESPONSE: dict[int, dict[str, object]] = {
    400: _problem("El cuerpo de la solicitud no es JSON válido"),
}

PROBLEM_RESPONSES: dict[int, dict[str, object]] = {
    401: _problem("Falta el access token o no es válido"),
    403: _problem("El usuario no tiene permiso para ver el canal"),
    404: _problem("El canal no existe"),
    422: _problem("Parámetros de la solicitud inválidos"),
    500: _problem("Error interno del servicio"),
}
