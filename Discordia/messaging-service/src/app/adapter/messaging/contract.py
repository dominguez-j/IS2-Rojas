"""Contratos de los eventos de mensajes que viajan por el exchange de mensajería.

Los nombres JSON en camelCase coinciden con el protocolo WebSocket y con ADR-011.
"""

from datetime import datetime
from typing import Literal, Self
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.application.model.mentions import MentionToken
from app.application.model.message import SCOPE_CHANNEL, SCOPE_DM, Message, ReactionUpdate


class MentionTokenPayload(BaseModel):
    """Mención resuelta dentro de un mensaje de canal."""

    kind: str
    target: str


class EventMessage(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    seq: int
    change_seq: int | None = Field(
        default=None, alias="changeSeq", exclude_if=lambda value: value is None
    )
    channel_id: UUID = Field(alias="channelId")
    author: str
    content: str
    created_at: datetime = Field(alias="createdAt")
    edited_at: datetime | None = Field(default=None, alias="editedAt")
    mentions: list[MentionTokenPayload] = Field(default_factory=list)
    attachment_upload_id: UUID | None = Field(
        default=None, alias="attachmentUploadId", exclude_if=lambda value: value is None
    )
    attachment_filename: str | None = Field(
        default=None, alias="attachmentFilename", exclude_if=lambda value: value is None
    )
    attachment_confirmed: bool = Field(
        default=False, alias="attachmentConfirmed", exclude_if=lambda value: not value
    )


class ChannelDeletedEvent(BaseModel):
    """Evento `channel.deleted` emitido por Server Service al eliminar un canal."""

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    type: Literal["channel.deleted"] = "channel.deleted"
    channel_id: UUID = Field(alias="channelId")
    server_id: UUID | None = Field(default=None, alias="serverId")
    occurred_at: datetime | None = Field(default=None, alias="occurredAt")
    deleted_by: str | None = Field(default=None, alias="deletedBy")


class _MessageSnapshotEvent(BaseModel):
    """Evento que lleva el mensaje completo; las subclases fijan el `type`."""

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    scope_type: Literal["channel"] = Field(default=SCOPE_CHANNEL, alias="scopeType")
    scope_id: UUID = Field(alias="scopeId")
    seq: int
    occurred_at: datetime = Field(alias="occurredAt")
    message: EventMessage

    @classmethod
    def from_message(
        cls,
        message: Message,
        *,
        event_id: UUID,
        occurred_at: datetime,
    ) -> Self:
        if message.seq is None:
            raise ValueError("El mensaje debe estar persistido antes de publicarse")
        return cls(
            event_id=event_id,
            scope_id=message.scope_id,
            seq=message.seq,
            occurred_at=occurred_at,
            message=EventMessage(
                id=message.id,
                seq=message.seq,
                change_seq=message.change_seq,
                channel_id=message.scope_id,
                author=message.author_username,
                content=message.content,
                created_at=message.created_at,
                edited_at=message.edited_at,
                attachment_upload_id=message.attachment_upload_id,
                attachment_filename=message.attachment_filename,
                attachment_confirmed=message.attachment_confirmed,
                mentions=[
                    MentionTokenPayload(kind=token.kind, target=token.target)
                    for token in message.mentions
                ],
            ),
        )

    def to_domain(self) -> Message:
        """Reconstruye el mensaje para entregarlo a los sockets locales."""
        return Message(
            id=self.message.id,
            scope_type=self.scope_type,
            scope_id=self.message.channel_id,
            author_username=self.message.author,
            content=self.message.content,
            created_at=self.message.created_at,
            seq=self.message.seq,
            change_seq=self.message.change_seq,
            edited_at=self.message.edited_at,
            attachment_upload_id=self.message.attachment_upload_id,
            attachment_filename=self.message.attachment_filename,
            attachment_confirmed=self.message.attachment_confirmed,
            mentions=tuple(
                MentionToken(kind=token.kind, target=token.target)
                for token in self.message.mentions
            ),
        )


class MessageCreatedEvent(_MessageSnapshotEvent):
    type: Literal["message.created"] = "message.created"


class MentionCreatedEvent(BaseModel):
    """Aviso de mención dirigido a un usuario, publicado una copia por destinatario.

    Reutiliza la routing key por usuario de los DMs: las conexiones ya mantienen ese binding.
    """

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    type: Literal["mention.created"] = "mention.created"
    target_username: str = Field(alias="targetUsername")
    channel_id: UUID = Field(alias="channelId")
    server_id: UUID = Field(alias="serverId")
    seq: int
    occurred_at: datetime = Field(alias="occurredAt")
    message: EventMessage

    @classmethod
    def from_message(
        cls,
        message: Message,
        *,
        target_username: str,
        server_id: UUID,
        event_id: UUID,
        occurred_at: datetime,
    ) -> Self:
        if message.scope_type != SCOPE_CHANNEL:
            raise ValueError("El evento de mención requiere un mensaje de canal")
        if message.seq is None:
            raise ValueError("El mensaje debe estar persistido antes de publicarse")
        return cls(
            event_id=event_id,
            target_username=target_username,
            channel_id=message.scope_id,
            server_id=server_id,
            seq=message.seq,
            occurred_at=occurred_at,
            message=EventMessage(
                id=message.id,
                seq=message.seq,
                change_seq=message.change_seq,
                channel_id=message.scope_id,
                author=message.author_username,
                content=message.content,
                created_at=message.created_at,
                edited_at=message.edited_at,
                attachment_upload_id=message.attachment_upload_id,
                attachment_filename=message.attachment_filename,
                attachment_confirmed=message.attachment_confirmed,
                mentions=[
                    MentionTokenPayload(kind=token.kind, target=token.target)
                    for token in message.mentions
                ],
            ),
        )

    def to_domain(self) -> Message:
        return Message(
            id=self.message.id,
            scope_type=SCOPE_CHANNEL,
            scope_id=self.channel_id,
            author_username=self.message.author,
            content=self.message.content,
            created_at=self.message.created_at,
            seq=self.message.seq,
            change_seq=self.message.change_seq,
            edited_at=self.message.edited_at,
            attachment_upload_id=self.message.attachment_upload_id,
            attachment_filename=self.message.attachment_filename,
            attachment_confirmed=self.message.attachment_confirmed,
            mentions=tuple(
                MentionToken(kind=token.kind, target=token.target)
                for token in self.message.mentions
            ),
        )


class DmEventMessage(BaseModel):
    """Mensaje DM dentro del evento entre instancias."""

    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    seq: int
    conversation_id: UUID = Field(alias="conversationId")
    author: str
    content: str
    created_at: datetime = Field(alias="createdAt")
    edited_at: datetime | None = Field(default=None, alias="editedAt")
    attachment_upload_id: UUID | None = Field(
        default=None, alias="attachmentUploadId", exclude_if=lambda value: value is None
    )
    attachment_filename: str | None = Field(
        default=None, alias="attachmentFilename", exclude_if=lambda value: value is None
    )
    attachment_confirmed: bool = Field(
        default=False, alias="attachmentConfirmed", exclude_if=lambda value: not value
    )


class DmMessageCreatedEvent(BaseModel):
    """Evento de un DM nuevo dirigido a uno de sus participantes.

    Se publica una copia por participante con `targetUsername` como routing key. Así cada
    instancia recibe el evento solo si tiene una conexión local del usuario destinatario.
    """

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    type: Literal["dm.message.created"] = "dm.message.created"
    scope_type: Literal["dm"] = Field(default=SCOPE_DM, alias="scopeType")
    conversation_id: UUID = Field(alias="conversationId")
    participants: tuple[str, str]
    target_username: str = Field(alias="targetUsername")
    seq: int
    occurred_at: datetime = Field(alias="occurredAt")
    message: DmEventMessage

    @classmethod
    def from_message(
        cls,
        message: Message,
        participants: tuple[str, str],
        *,
        target_username: str,
        event_id: UUID,
        occurred_at: datetime,
    ) -> Self:
        if message.scope_type != SCOPE_DM:
            raise ValueError("El evento DM requiere un mensaje de scope dm")
        if message.seq is None:
            raise ValueError("El mensaje debe estar persistido antes de publicarse")
        return cls(
            event_id=event_id,
            conversation_id=message.scope_id,
            participants=participants,
            target_username=target_username,
            seq=message.seq,
            occurred_at=occurred_at,
            message=DmEventMessage(
                id=message.id,
                seq=message.seq,
                conversation_id=message.scope_id,
                author=message.author_username,
                content=message.content,
                created_at=message.created_at,
                edited_at=message.edited_at,
                attachment_upload_id=message.attachment_upload_id,
                attachment_filename=message.attachment_filename,
                attachment_confirmed=message.attachment_confirmed,
            ),
        )

    def to_domain(self) -> Message:
        return Message(
            id=self.message.id,
            scope_type=SCOPE_DM,
            scope_id=self.message.conversation_id,
            author_username=self.message.author,
            content=self.message.content,
            created_at=self.message.created_at,
            seq=self.message.seq,
            edited_at=self.message.edited_at,
            attachment_upload_id=self.message.attachment_upload_id,
            attachment_filename=self.message.attachment_filename,
            attachment_confirmed=self.message.attachment_confirmed,
        )


class DmMessageUpdatedEvent(BaseModel):
    """Edición de un DM dirigida a uno de sus participantes."""

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    type: Literal["dm.message.updated"] = "dm.message.updated"
    scope_type: Literal["dm"] = Field(default=SCOPE_DM, alias="scopeType")
    conversation_id: UUID = Field(alias="conversationId")
    participants: tuple[str, str]
    target_username: str = Field(alias="targetUsername")
    seq: int
    occurred_at: datetime = Field(alias="occurredAt")
    message: DmEventMessage

    @classmethod
    def from_message(
        cls,
        message: Message,
        participants: tuple[str, str],
        *,
        target_username: str,
        event_id: UUID,
        occurred_at: datetime,
    ) -> Self:
        if message.scope_type != SCOPE_DM:
            raise ValueError("El evento DM requiere un mensaje de scope dm")
        if message.seq is None:
            raise ValueError("El mensaje debe estar persistido antes de publicarse")
        return cls(
            event_id=event_id,
            conversation_id=message.scope_id,
            participants=participants,
            target_username=target_username,
            seq=message.seq,
            occurred_at=occurred_at,
            message=DmEventMessage(
                id=message.id,
                seq=message.seq,
                conversation_id=message.scope_id,
                author=message.author_username,
                content=message.content,
                created_at=message.created_at,
                edited_at=message.edited_at,
                attachment_upload_id=message.attachment_upload_id,
                attachment_filename=message.attachment_filename,
                attachment_confirmed=message.attachment_confirmed,
            ),
        )

    def to_domain(self) -> Message:
        return Message(
            id=self.message.id,
            scope_type=SCOPE_DM,
            scope_id=self.message.conversation_id,
            author_username=self.message.author,
            content=self.message.content,
            created_at=self.message.created_at,
            seq=self.message.seq,
            edited_at=self.message.edited_at,
            attachment_upload_id=self.message.attachment_upload_id,
            attachment_filename=self.message.attachment_filename,
            attachment_confirmed=self.message.attachment_confirmed,
        )


class DmMessageDeletedEvent(BaseModel):
    """Borrado de un DM dirigido a uno de sus participantes."""

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    type: Literal["dm.message.deleted"] = "dm.message.deleted"
    scope_type: Literal["dm"] = Field(default=SCOPE_DM, alias="scopeType")
    conversation_id: UUID = Field(alias="conversationId")
    participants: tuple[str, str]
    target_username: str = Field(alias="targetUsername")
    seq: int
    occurred_at: datetime = Field(alias="occurredAt")
    message_id: UUID = Field(alias="messageId")
    deleted_at: datetime = Field(alias="deletedAt")
    deleted_by: str | None = Field(default=None, alias="deletedBy")

    @classmethod
    def from_message(
        cls,
        message: Message,
        participants: tuple[str, str],
        *,
        target_username: str,
        event_id: UUID,
        occurred_at: datetime,
    ) -> Self:
        if message.scope_type != SCOPE_DM:
            raise ValueError("El evento DM requiere un mensaje de scope dm")
        if message.seq is None or message.deleted_at is None:
            raise ValueError("El mensaje debe estar borrado y persistido antes de publicarse")
        return cls(
            event_id=event_id,
            conversation_id=message.scope_id,
            participants=participants,
            target_username=target_username,
            seq=message.seq,
            occurred_at=occurred_at,
            message_id=message.id,
            deleted_at=message.deleted_at,
            deleted_by=message.deleted_by,
        )


class MessageUpdatedEvent(_MessageSnapshotEvent):
    """Mensaje editado: mismo `seq` y el contenido nuevo con su `editedAt`.

    Viaja completo (no solo el diff) para que cada instancia lo entregue sin leer la base.
    """

    type: Literal["message.updated"] = "message.updated"


class ModerationMessageDeletedEvent(BaseModel):
    """Evento de auditoría que Messaging publica al borrar un mensaje de canal.

    Server Service lo consume para registrar `message_deleted` en el log de auditoría del
    servidor. El mensaje ya está borrado y persistido cuando se construye.
    """

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    type: Literal["moderation.message_deleted"] = "moderation.message_deleted"
    server_id: UUID = Field(alias="serverId")
    channel_id: UUID = Field(alias="channelId")
    message_id: UUID = Field(alias="messageId")
    deleted_by: str = Field(alias="deletedBy")
    occurred_at: datetime = Field(alias="occurredAt")

    @classmethod
    def from_message(
        cls,
        message: Message,
        *,
        server_id: UUID,
        event_id: UUID,
    ) -> "ModerationMessageDeletedEvent":
        if message.deleted_at is None or message.deleted_by is None:
            raise ValueError("El mensaje debe estar borrado y persistido antes de publicarse")
        return cls(
            event_id=event_id,
            server_id=server_id,
            channel_id=message.scope_id,
            message_id=message.id,
            deleted_by=message.deleted_by,
            occurred_at=message.deleted_at,
        )


class MessageDeletedEvent(BaseModel):
    """Tombstone que reemplaza al `message.created` cuando el mensaje se elimina."""

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    type: Literal["message.deleted"] = "message.deleted"
    scope_type: Literal["channel"] = Field(default=SCOPE_CHANNEL, alias="scopeType")
    scope_id: UUID = Field(alias="scopeId")
    seq: int
    change_seq: int | None = Field(
        default=None, alias="changeSeq", exclude_if=lambda value: value is None
    )
    occurred_at: datetime = Field(alias="occurredAt")
    message_id: UUID = Field(alias="messageId")
    deleted_at: datetime = Field(alias="deletedAt")
    deleted_by: str | None = Field(default=None, alias="deletedBy")

    @classmethod
    def from_message(
        cls,
        message: Message,
        *,
        event_id: UUID,
        occurred_at: datetime,
    ) -> "MessageDeletedEvent":
        if message.seq is None or message.deleted_at is None:
            raise ValueError("El mensaje debe estar borrado y persistido antes de publicarse")
        return cls(
            event_id=event_id,
            scope_id=message.scope_id,
            seq=message.seq,
            change_seq=message.change_seq,
            occurred_at=occurred_at,
            message_id=message.id,
            deleted_at=message.deleted_at,
            deleted_by=message.deleted_by,
        )


class ReactionUpdatedEvent(BaseModel):
    """Resumen vigente de un emoji después de agregarlo o quitarlo."""

    model_config = ConfigDict(populate_by_name=True)

    event_id: UUID = Field(alias="eventId")
    type: Literal["reaction.updated"] = "reaction.updated"
    message_id: UUID = Field(alias="messageId")
    channel_id: UUID = Field(alias="channelId")
    message_seq: int = Field(alias="messageSeq")
    emoji: str
    usernames: tuple[str, ...]
    occurred_at: datetime = Field(alias="occurredAt")

    @classmethod
    def from_domain(
        cls,
        reaction: ReactionUpdate,
        *,
        event_id: UUID,
        occurred_at: datetime,
    ) -> "ReactionUpdatedEvent":
        return cls(
            event_id=event_id,
            message_id=reaction.message_id,
            channel_id=reaction.channel_id,
            message_seq=reaction.message_seq,
            emoji=reaction.emoji,
            usernames=reaction.usernames,
            occurred_at=occurred_at,
        )

    def to_domain(self) -> ReactionUpdate:
        return ReactionUpdate(
            message_id=self.message_id,
            channel_id=self.channel_id,
            message_seq=self.message_seq,
            emoji=self.emoji,
            usernames=self.usernames,
        )
