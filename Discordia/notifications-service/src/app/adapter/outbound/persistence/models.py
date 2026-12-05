from datetime import datetime
from uuid import UUID

from sqlalchemy import (
    Boolean,
    DateTime,
    ForeignKeyConstraint,
    Integer,
    String,
    UniqueConstraint,
    Uuid,
)
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column


class Base(DeclarativeBase):
    pass


class EmailDeliveryModel(Base):
    __tablename__ = "email_deliveries"

    delivery_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    message_id: Mapped[UUID] = mapped_column(Uuid, nullable=False, unique=True)
    correlation_id: Mapped[str] = mapped_column(String(100), nullable=False)
    recipient: Mapped[str] = mapped_column(String(320), nullable=False)
    template_id: Mapped[str] = mapped_column(String(100), nullable=False)
    template_version: Mapped[int] = mapped_column(Integer, nullable=False)
    status: Mapped[str] = mapped_column(String(32), nullable=False)
    attempts: Mapped[int] = mapped_column(Integer, nullable=False, default=1)
    provider_message_id: Mapped[str | None] = mapped_column(String(255))
    last_error_code: Mapped[str | None] = mapped_column(String(100))
    expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    lease_until: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    retry_after: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    sent_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class PushInstallationModel(Base):
    __tablename__ = "push_installations"
    __table_args__ = (
        UniqueConstraint("environment", "push_token", name="uq_push_installation_token"),
    )

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    installation_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    username: Mapped[str] = mapped_column(String(22), nullable=False)
    session_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    platform: Mapped[str] = mapped_column(String(7), nullable=False)
    provider: Mapped[str] = mapped_column(String(7), nullable=False, server_default="expo")
    push_token: Mapped[str | None] = mapped_column(String(2048))
    registration_version: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    paused: Mapped[bool] = mapped_column(Boolean, nullable=False, server_default="false")
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)


class PushSessionRevocationModel(Base):
    __tablename__ = "push_session_revocations"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    session_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    revoked_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)


class PushDestinationModel(Base):
    __tablename__ = "push_destinations"
    __table_args__ = (
        UniqueConstraint("environment", "legacy_installation_id"),
        UniqueConstraint("environment", "provider", "provider_identity"),
    )

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    destination_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    legacy_installation_id: Mapped[UUID | None] = mapped_column(Uuid)
    gateway_installation_id: Mapped[UUID | None] = mapped_column(Uuid)
    platform: Mapped[str] = mapped_column(String(7), nullable=False)
    provider: Mapped[str] = mapped_column(String(7), nullable=False)
    push_token: Mapped[str | None] = mapped_column(String(2048))
    provider_identity: Mapped[str | None] = mapped_column(String(2048))
    generation: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)


class PushInstallationAccountModel(Base):
    __tablename__ = "push_installation_accounts"
    __table_args__ = (
        ForeignKeyConstraint(
            ("environment", "destination_id"),
            ("push_destinations.environment", "push_destinations.destination_id"),
            ondelete="CASCADE",
        ),
    )

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    destination_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    username: Mapped[str] = mapped_column(String(22), primary_key=True)
    session_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    registration_version: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    paused: Mapped[bool] = mapped_column(Boolean, nullable=False, server_default="false")
    removed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)


class PushDeliveryInstallation(Base):
    __tablename__ = "push_delivery_installations"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    installation_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    username: Mapped[str] = mapped_column(String(22), primary_key=True)
    session_id: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    provider: Mapped[str] = mapped_column(String(7), nullable=False)
    push_token: Mapped[str | None] = mapped_column(String(2048))
    destination_version: Mapped[UUID] = mapped_column(Uuid, nullable=False)
    paused: Mapped[bool] = mapped_column(Boolean, nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    linked: Mapped[bool] = mapped_column(Boolean, nullable=False)


class PushChatDeliveryAttemptModel(Base):
    __tablename__ = "push_chat_delivery_attempts"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    scope: Mapped[str] = mapped_column(String(7), primary_key=True)
    message_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    destination_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    username: Mapped[str] = mapped_column(String(22), primary_key=True)
    attempted_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)


class PushCallDeliveryAttemptModel(Base):
    __tablename__ = "push_call_delivery_attempts"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    call_id: Mapped[UUID] = mapped_column(primary_key=True)
    destination_id: Mapped[UUID] = mapped_column(primary_key=True)
    username: Mapped[str] = mapped_column(String(22), primary_key=True)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class UserMuteModel(Base):
    __tablename__ = "push_user_mutes"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    owner: Mapped[str] = mapped_column(String(22), primary_key=True)
    target: Mapped[str] = mapped_column(String(22), primary_key=True)
    muted_until: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class ScopeMuteModel(Base):
    __tablename__ = "push_scope_mutes"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    owner: Mapped[str] = mapped_column(String(22), primary_key=True)
    scope: Mapped[str] = mapped_column(String(7), primary_key=True)
    target: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    muted_until: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class ServerBindingModel(Base):
    __tablename__ = "push_server_bindings"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    server_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)


class DmBindingModel(Base):
    __tablename__ = "push_dm_bindings"

    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    username: Mapped[str] = mapped_column(String(22), primary_key=True)
