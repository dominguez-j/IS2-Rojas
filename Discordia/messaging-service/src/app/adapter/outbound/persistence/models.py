from datetime import datetime
from uuid import UUID

from sqlalchemy import BigInteger, DateTime, FetchedValue, ForeignKey, String, Text, Uuid
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column, relationship


class Base(DeclarativeBase):
    pass


class MessageModel(Base):
    """Fila de `messages`; el esquema lo administra la migración 001."""

    __tablename__ = "messages"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    # `server_default` le indica a SQLAlchemy que el BIGSERIAL de PostgreSQL genera el valor:
    # el INSERT omite la columna y el valor se recupera con `refresh`.
    seq: Mapped[int | None] = mapped_column(BigInteger, unique=True, server_default=FetchedValue())
    change_seq: Mapped[int | None] = mapped_column(
        BigInteger, nullable=False, server_default=FetchedValue()
    )
    scope_type: Mapped[str] = mapped_column(String(16), nullable=False)
    scope_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    author_username: Mapped[str] = mapped_column(String(22), nullable=False)
    content: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    edited_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    deleted_by: Mapped[str | None] = mapped_column(String(22))
    nonce: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    attachment_upload_id: Mapped[UUID | None] = mapped_column(
        Uuid, ForeignKey("prepared_message_attachments.upload_id"), unique=True
    )
    prepared_attachment: Mapped["PreparedMessageAttachmentModel | None"] = relationship(
        lazy="selectin", viewonly=True
    )


class ScopeGuardModel(Base):
    """Fila de `scope_guards`; el esquema lo administra la migración 015."""

    __tablename__ = "scope_guards"

    scope_type: Mapped[str] = mapped_column(String(16), primary_key=True)
    scope_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class PreparedMessageAttachmentModel(Base):
    __tablename__ = "prepared_message_attachments"

    upload_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    author_username: Mapped[str] = mapped_column(String(22), nullable=False)
    scope_type: Mapped[str] = mapped_column(String(16), nullable=False)
    scope_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    consumed: Mapped[bool] = mapped_column(nullable=False, server_default=FetchedValue())
    link_before: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    cleanup_closed: Mapped[bool] = mapped_column(nullable=False, server_default=FetchedValue())
    filename: Mapped[str | None] = mapped_column(String(255))
    confirmed_generation: Mapped[int | None] = mapped_column(BigInteger)
    confirmed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    replay_after: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=FetchedValue()
    )
    replay_token: Mapped[UUID | None] = mapped_column(Uuid)
    replay_closed: Mapped[bool] = mapped_column(server_default=FetchedValue())


class AttachmentDeletionModel(Base):
    __tablename__ = "attachment_deletion_outbox"

    deletion_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    message_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    upload_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    actor_id: Mapped[str] = mapped_column(String(22), nullable=False)
    scope_type: Mapped[str] = mapped_column(String(16), nullable=False)
    scope_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    next_attempt_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=FetchedValue()
    )
    dispatch_token: Mapped[UUID | None] = mapped_column(Uuid)
    confirmed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    result: Mapped[str | None] = mapped_column(String(12))


class MessageMentionModel(Base):
    """Token de mención de un mensaje; el esquema lo administra la migración 005."""

    __tablename__ = "message_mentions"

    message_id: Mapped[UUID] = mapped_column(
        Uuid, ForeignKey("messages.id", ondelete="CASCADE"), primary_key=True
    )
    kind: Mapped[str] = mapped_column(String(16), primary_key=True)
    target: Mapped[str] = mapped_column(String(30), primary_key=True)


class MessageMentionRecipientModel(Base):
    """Destinatario resuelto de una mención; el esquema lo administra la migración 005."""

    __tablename__ = "message_mention_recipients"

    message_id: Mapped[UUID] = mapped_column(
        Uuid, ForeignKey("messages.id", ondelete="CASCADE"), primary_key=True
    )
    username: Mapped[str] = mapped_column(String(22), primary_key=True)
    seq: Mapped[int] = mapped_column(BigInteger, nullable=False)


class MessageReactionModel(Base):
    """Una reacción por usuario, emoji y mensaje; el esquema lo administra la migración 006."""

    __tablename__ = "message_reactions"

    message_id: Mapped[UUID] = mapped_column(
        Uuid, ForeignKey("messages.id", ondelete="CASCADE"), primary_key=True
    )
    username: Mapped[str] = mapped_column(String(22), primary_key=True)
    emoji: Mapped[str] = mapped_column(String(32), primary_key=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, server_default=FetchedValue()
    )


class ChannelReadStateModel(Base):
    """Fila de `channel_read_states`; el esquema lo administra la migración 002."""

    __tablename__ = "channel_read_states"

    username: Mapped[str] = mapped_column(String(22), primary_key=True)
    channel_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    last_read_seq: Mapped[int] = mapped_column(BigInteger, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, server_default=FetchedValue()
    )


class DmConversationModel(Base):
    """Fila de `dm_conversations`; el esquema lo administra la migración 003."""

    __tablename__ = "dm_conversations"

    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    user_low: Mapped[str] = mapped_column(String(22), nullable=False)
    user_high: Mapped[str] = mapped_column(String(22), nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)


class ConversationReadStateModel(Base):
    """Fila de `conversation_read_states`; el esquema lo administra la migración 004."""

    __tablename__ = "conversation_read_states"

    username: Mapped[str] = mapped_column(String(22), primary_key=True)
    conversation_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    last_read_seq: Mapped[int] = mapped_column(BigInteger, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, server_default=FetchedValue()
    )
