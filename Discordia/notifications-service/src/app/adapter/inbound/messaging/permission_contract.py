from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

GENERATION_ALLOCATE = "server.permissions.generation-allocate.v2"
GENERATION_ACTIVATE = "server.permissions.generation-activate.v2"
GENERATION_QUERY = "server.permissions.generation-query.v2"
GENERATION_RESULT = "notifications.permissions.generation-response.v2"
PERMISSION_RESULT = "notifications.permissions.result.v2"
AUTH_CHANGED_V2 = "server.authorization.changed.v2"
READERS_RESPONSE_V2 = "server.channel.readers-response.notifications.v2"
MEMBERSHIP_RESPONSE_V2 = "server.membership.user-servers-response.v2"
READERS_REQUEST_V2 = "server.channel.readers.v2"
MEMBERSHIP_REQUEST_V2 = "server.membership.user-servers.v2"

GENERATION_KEYS = (GENERATION_ALLOCATE, GENERATION_ACTIVATE, GENERATION_QUERY)


class GenerationCommand(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    eventId: UUID
    type: Literal[
        "server.permissions.generation-allocate",
        "server.permissions.generation-activate",
        "server.permissions.generation-query",
    ]
    source: Literal["server"]
    version: Literal[2]
    operationKey: str | None = Field(default=None, min_length=1, max_length=160)
    generation: int | None = Field(default=None, ge=2, le=2**63 - 1)
