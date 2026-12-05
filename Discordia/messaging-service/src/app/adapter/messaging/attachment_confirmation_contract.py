import re
from typing import Literal, Self
from uuid import UUID

from pydantic import AwareDatetime, BaseModel, Field, field_validator, model_validator

UTC_TIMESTAMP = re.compile(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,6})?(Z|\+00:00)")


class AttachmentUploadConfirmed(BaseModel):
    event_type: Literal["MessageAttachmentUploadConfirmed.v1"]
    event_id: UUID
    upload_id: UUID
    generation: int = Field(strict=True, gt=0, le=2**63 - 1)
    confirmed_at: AwareDatetime

    @field_validator("confirmed_at", mode="before")
    @classmethod
    def validate_utc_time(cls, value: object) -> str:
        if not isinstance(value, str) or not UTC_TIMESTAMP.fullmatch(value):
            raise ValueError("confirmed_at must be a UTC timestamp with at most six decimals")
        return value

    @model_validator(mode="after")
    def validate_identity(self) -> Self:
        if self.event_id != self.upload_id:
            raise ValueError("event_id must equal upload_id")
        return self


class AttachmentConfirmationReplayClosed(BaseModel):
    event_type: Literal["MessageAttachmentUploadReplayClosed.v1"]
    upload_id: UUID
