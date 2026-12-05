"""Contratos v1 de consulta de membresías por AMQP."""

from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, JsonValue, StringConstraints, model_validator

from app.application.model.notification import Username
from app.application.model.server_membership import UserServersMembershipQuery

SERVER_REQUESTS_EXCHANGE = "request-to.server"
SERVER_EVENTS_EXCHANGE = "server.events"
USER_SERVERS_MEMBERSHIP_REQUEST_KEY = "server.membership.user-servers.v1"
USER_SERVERS_MEMBERSHIP_RESPONSE_KEY = "server.membership.user-servers-response.v1"
USER_SERVERS_MEMBERSHIP_REQUEST_QUEUE = "server.membership.user-servers.v1"
USER_SERVERS_MEMBERSHIP_RESPONSE_QUEUE = "messaging.realtime.server.membership"

ServiceName = Annotated[str, StringConstraints(pattern=r"^[a-z][a-z0-9-]*$")]


class _Contract(BaseModel):
    model_config = ConfigDict(populate_by_name=True)


class MembershipRequestPayload(_Contract):
    username: Username
    context: dict[str, JsonValue] | None = None


class UserServersMembershipRequest(_Contract):
    event_id: UUID = Field(alias="eventId")
    source: ServiceName
    type: Literal["user-servers-membership-request"]
    version: Annotated[int, Field(strict=True, ge=1, le=1)]
    payload: MembershipRequestPayload

    @classmethod
    def from_query(
        cls, query: UserServersMembershipQuery, *, source: str = "messaging"
    ) -> "UserServersMembershipRequest":
        return cls(
            eventId=query.request_id,
            source=source,
            type="user-servers-membership-request",
            version=1,
            payload=MembershipRequestPayload(username=query.username, context=query.context),
        )


class MembershipResolved(_Contract):
    model_config = ConfigDict(populate_by_name=True, extra="forbid")

    username: Username
    status: Literal["resolved"]
    server_ids: list[UUID] = Field(alias="serverIds", json_schema_extra={"uniqueItems": True})
    context: dict[str, JsonValue] | None = None

    @model_validator(mode="after")
    def unique_servers(self) -> "MembershipResolved":
        if len(self.server_ids) != len(set(self.server_ids)):
            raise ValueError("serverIds debe contener identificadores únicos")
        return self


class MembershipFailed(_Contract):
    username: Username
    status: Literal["failed"]
    error_code: Literal["membership_lookup_failed"] = Field(alias="errorCode")
    context: dict[str, JsonValue] | None = None

    model_config = ConfigDict(populate_by_name=True, extra="forbid")


class UserServersMembershipResponse(_Contract):
    event_id: UUID = Field(alias="eventId")
    source: Literal["server"]
    type: Literal["user-servers-membership-response"]
    version: Annotated[int, Field(strict=True, ge=1, le=1)]
    correlation_id: UUID = Field(alias="correlationId")
    payload: Annotated[MembershipResolved | MembershipFailed, Field(discriminator="status")]
