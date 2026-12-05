from dataclasses import dataclass
from datetime import datetime
from typing import Literal, Protocol
from uuid import UUID


@dataclass(frozen=True, slots=True)
class UploadDestination:
    scope_id: UUID
    server_id: UUID | None = None


@dataclass(frozen=True, slots=True)
class UploadGrant:
    upload_id: UUID
    url: str
    headers: dict[str, str]
    expires_at: datetime


type UploadStatus = Literal["PENDING", "CONFIRMED", "CLOSED"]
type AttachmentClosureResult = Literal["CLOSED", "LINKED", "NOT_DUE", "CONFLICT"]
type AttachmentConfirmationResult = Literal[
    "APPLIED", "DUPLICATE", "IGNORED", "MISSING", "CONFLICT"
]


class AttachmentConfirmations(Protocol):
    async def confirm_attachment(
        self, upload_id: UUID, generation: int, confirmed_at: datetime
    ) -> AttachmentConfirmationResult: ...


@dataclass(frozen=True, slots=True)
class AttachmentClosureRequest:
    upload_id: UUID
    actor_id: str
    scope_type: Literal["channel", "dm"]
    scope_id: UUID
    eligible_at: datetime


class UnlinkedAttachmentClosure(Protocol):
    async def close_unlinked_attachment(
        self, request: AttachmentClosureRequest
    ) -> AttachmentClosureResult: ...


class MessageUploadReservations(Protocol):
    async def reserve(
        self, actor: str, key: UUID, destination: UploadDestination, filename: str
    ) -> UploadGrant: ...

    async def status(self, actor: str, upload_id: UUID) -> UploadStatus: ...


class PreparedMessageAttachments(Protocol):
    async def record_prepared_attachment(
        self,
        upload_id: UUID,
        author: str,
        scope_type: str,
        scope_id: UUID,
        *,
        link_before: datetime,
        filename: str | None = None,
    ) -> None: ...


class ChannelAttachmentLinks(Protocol):
    async def has_active_channel_attachment(self, upload_id: UUID, channel_id: UUID) -> bool: ...


class DirectAttachmentAccess(Protocol):
    async def find_readable_attachment_message(
        self, upload_id: UUID, conversation_id: UUID, username: str
    ) -> UUID | None: ...


class AttachmentDeletionDispatch(Protocol):
    def wake(self, message_id: UUID) -> None: ...


class AttachmentDeletionResults(Protocol):
    async def accept_result(self, deletion_id: UUID, upload_id: UUID, result: str) -> bool: ...
