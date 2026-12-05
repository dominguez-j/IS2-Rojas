from asyncio import sleep, timeout
from collections.abc import Callable
from typing import Annotated, Literal
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitMessage
from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, StringConstraints

from app.adapter.inbound.messaging.chat_push import Username, dm_push_key
from app.adapter.inbound.messaging.chat_push_bindings import (
    CHAT_PUSH_EXCHANGE,
    DM_PUSH_QUEUE,
    SERVER_PUSH_QUEUE,
)
from app.adapter.inbound.messaging.permission_contract import (
    AUTH_CHANGED_V2,
    GENERATION_ACTIVATE,
    GENERATION_ALLOCATE,
    GENERATION_KEYS,
    GENERATION_QUERY,
    MEMBERSHIP_REQUEST_V2,
    MEMBERSHIP_RESPONSE_V2,
    READERS_REQUEST_V2,
    READERS_RESPONSE_V2,
    GenerationCommand,
)
from app.adapter.inbound.messaging.raw_message import decode_raw
from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
from app.application.model.chat_push import ChannelMessagePush
from app.application.port.outbound.binding_projection import BindingEffect
from app.application.port.outbound.permission_protocol import (
    PermissionProtocol,
    PermissionPublication,
)
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable
from app.application.port.outbound.push_permission_state import (
    AuthorizationChange,
    PermissionChange,
    PermissionStateUnavailable,
)
from app.application.service.durable_channel_push import DurableChannelPush
from app.core.logging import get_logger

log = get_logger(__name__)

READERS_REQUEST = "server.channel.readers.v1"
READERS_RESPONSE = "server.channel.readers-response.notifications.v1"
MEMBERSHIP_REQUEST = "server.membership.user-servers.v1"
MEMBERSHIP_RESPONSE = "server.membership.user-servers-response.v1"
AUTH_CHANGED = "server.authorization.changed.v1"
CHANNEL_DELETED = "channel.deleted.v1"
_READER_ONLY_REASONS = frozenset(
    {
        "role_updated",
        "role_deleted",
        "role_assigned",
        "role_removed",
        "member_muted",
        "member_unmuted",
        "channel_permissions_overridden",
        "blocked_words_updated",
        "ownership_transferred",
    }
)


def server_push_key(server: UUID, channel: UUID | Literal["*"]) -> str:
    return f"message.notification.server.{server}.canal.{channel}.v1"


class ChannelEvent(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    eventId: UUID
    messageId: UUID
    occurredAt: AwareDatetime
    scope: Literal["channel"]
    serverId: UUID
    channelId: UUID
    authorUsername: Username
    contentSlice: Annotated[str, StringConstraints(max_length=40)]


class Response(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    eventId: UUID
    source: Literal["server"]
    version: Literal[1]
    correlationId: UUID


class ReadersResolved(BaseModel):
    model_config = ConfigDict(extra="forbid")
    serverId: UUID
    channelId: UUID
    status: Literal["resolved"]
    usernames: list[Username] = Field(max_length=100)
    nextCursor: str | None = Field(max_length=22)


class ReadersUnavailable(BaseModel):
    model_config = ConfigDict(extra="forbid")
    serverId: UUID
    channelId: UUID
    status: Literal["failed", "not_found"]


class ReadersResponse(Response):
    type: Literal["channel-readers-response"]
    payload: Annotated[ReadersResolved | ReadersUnavailable, Field(discriminator="status")]


class MembershipResolved(BaseModel):
    username: Username
    status: Literal["resolved"]
    serverIds: list[UUID]


class MembershipFailed(BaseModel):
    username: Username
    status: Literal["failed"]
    errorCode: Literal["membership_lookup_failed"]


class MembershipResponse(Response):
    type: Literal["user-servers-membership-response"]
    payload: Annotated[MembershipResolved | MembershipFailed, Field(discriminator="status")]


class AuthorizationChanged(BaseModel):
    type: Literal["server.authorization.changed"]
    version: Literal[1]
    serverId: UUID
    usernames: list[Username]
    eventId: UUID | None = None
    channelIds: list[UUID] = Field(default_factory=list)
    reason: str | None = None

    def permission_change(self) -> AuthorizationChange:
        users = () if self.reason in _READER_ONLY_REASONS else tuple(self.usernames)
        return AuthorizationChange(self.eventId, self.serverId, tuple(self.channelIds), users)


Revision = Annotated[int, Field(ge=0, le=2**63 - 1)]


class ReadersResponseV2(ReadersResponse):
    version: Literal[2]
    generation: int = Field(ge=2, le=2**63 - 1)
    revision: Revision


class MembershipResponseV2(MembershipResponse):
    version: Literal[2]
    generation: int = Field(ge=2, le=2**63 - 1)
    revision: Revision


class AuthorizationChangedV2(AuthorizationChanged):
    model_config = ConfigDict(extra="forbid", strict=True)
    version: Literal[2]
    source: Literal["server"]
    eventId: UUID
    generation: int = Field(ge=2, le=2**63 - 1)
    readerRevision: Revision
    membershipRevisions: dict[Username, Revision]
    occurredAt: AwareDatetime

    def versioned_change(self) -> PermissionChange:
        change = self.permission_change()
        if set(change.membership_users) != self.membershipRevisions.keys():
            raise ValueError("Membership revision is required for every affected account")
        return PermissionChange(
            change, self.generation, self.membershipRevisions, self.readerRevision
        )


class ChannelDeleted(BaseModel):
    type: Literal["channel.deleted"]
    eventId: UUID | None = None
    serverId: UUID
    channelId: UUID


class ChannelPushMessaging:
    def __init__(
        self,
        broker: RabbitBroker,
        requests: str,
        events: str,
        *,
        durable_requests: bool = False,
        versioned: bool = False,
    ) -> None:
        self._broker = broker
        self._durable_requests = durable_requests
        self._versioned = versioned
        self._requests = RabbitExchange(requests, type=ExchangeType.TOPIC, durable=True)
        self._events = RabbitExchange(events, type=ExchangeType.TOPIC, durable=True)

    def register(self, provider: Callable[[], "ChannelPushRuntime | None"]) -> None:
        @self._broker.subscriber(SERVER_PUSH_QUEUE, ack_policy=AckPolicy.MANUAL, decoder=decode_raw)
        async def consume(body: bytes, message: RabbitMessage) -> None:
            try:
                runtime = provider()
                if runtime is not None:
                    key = message.raw_message.routing_key
                    exchange = message.raw_message.exchange
                    if exchange == CHAT_PUSH_EXCHANGE.name:
                        event = ChannelEvent.model_validate_json(body)
                        if runtime.channel_enabled and key == server_push_key(
                            event.serverId, event.channelId
                        ):
                            await runtime.service.message(
                                ChannelMessagePush(
                                    event.messageId,
                                    event.serverId,
                                    event.channelId,
                                    event.authorUsername,
                                    event.contentSlice,
                                )
                            )
                    elif exchange == self._events.name:
                        await runtime.control(key, body)
            except (PermissionStateUnavailable, InstallationStoreUnavailable) as error:
                log.warning("push.channel.retryable", error_type=type(error).__name__)
                await sleep(0.5)
                await message.nack(requeue=True)
                return
            except Exception as error:
                log.warning("push.channel.discarded", error_type=type(error).__name__)
            await message.ack()

    async def setup(self) -> None:
        queue = await self._broker.declare_queue(SERVER_PUSH_QUEUE)
        exchange = await self._broker.declare_exchange(self._events)
        keys = (READERS_RESPONSE, MEMBERSHIP_RESPONSE, AUTH_CHANGED, CHANNEL_DELETED)
        if self._versioned:
            keys += (*GENERATION_KEYS, AUTH_CHANGED_V2, READERS_RESPONSE_V2, MEMBERSHIP_RESPONSE_V2)
        for key in keys:
            await queue.bind(exchange, key, timeout=2)

    async def readers(
        self,
        request: UUID,
        server: UUID,
        channel: UUID,
        cursor: str | None,
        *,
        epoch: int = 1,
    ) -> None:
        await self._publish(
            request,
            READERS_REQUEST_V2 if epoch > 1 else READERS_REQUEST,
            "channel-readers-request",
            {
                "serverId": str(server),
                "channelId": str(channel),
                "cursor": cursor,
            },
            epoch=epoch,
        )

    async def memberships(self, request: UUID, username: str, *, epoch: int = 1) -> None:
        await self._publish(
            request,
            MEMBERSHIP_REQUEST_V2 if epoch > 1 else MEMBERSHIP_REQUEST,
            "user-servers-membership-request",
            {
                "username": username,
            },
            epoch=epoch,
        )

    async def _publish(
        self, request: UUID, key: str, kind: str, payload: dict, *, epoch: int = 1
    ) -> None:
        async with timeout(2):
            await self._broker.publish(
                {
                    "eventId": str(request),
                    "source": "notifications",
                    "type": kind,
                    "version": 2 if epoch > 1 else 1,
                    **({"generation": epoch} if epoch > 1 else {}),
                    "payload": payload,
                },
                exchange=self._requests,
                routing_key=key,
                mandatory=self._durable_requests,
                persist=self._durable_requests,
            )

    async def publish_result(self, publication: PermissionPublication) -> None:
        async with timeout(2):
            await self._broker.publish(
                publication.body,
                exchange=self._requests,
                routing_key=publication.routing_key,
                mandatory=True,
                persist=True,
                message_id=str(publication.event_id),
            )

    async def apply_binding(self, effect: BindingEffect) -> None:
        queue, key = (
            (DM_PUSH_QUEUE, dm_push_key(effect.target))
            if effect.kind == "dm"
            else (SERVER_PUSH_QUEUE, server_push_key(UUID(effect.target), "*"))
        )
        target = await self._broker.declare_queue(queue)
        if effect.desired:
            await target.bind(CHAT_PUSH_EXCHANGE.name, key, timeout=2, robust=False)
        else:
            await target.unbind(CHAT_PUSH_EXCHANGE.name, key, timeout=2)

    async def apply_bindings(self, desired: set[UUID], obsolete: set[UUID]) -> None:
        if not desired and not obsolete:
            return
        queue = await self._broker.declare_queue(SERVER_PUSH_QUEUE)
        for server in desired:
            await queue.bind(
                CHAT_PUSH_EXCHANGE.name, server_push_key(server, "*"), timeout=2, robust=False
            )
        for server in obsolete:
            await queue.unbind(CHAT_PUSH_EXCHANGE.name, server_push_key(server, "*"), timeout=2)


class ChannelPushRuntime:
    def __init__(
        self,
        service: DurableChannelPush,
        state: DurableChannelPush,
        messaging: ChannelPushMessaging,
        store: SqlAlchemyChatPushStore,
        environment: str,
        *,
        bindings_changed: Callable[[], None] = lambda: None,
        protocol: PermissionProtocol | None = None,
        channel_enabled: bool = True,
    ) -> None:
        self._protocol = protocol
        self.channel_enabled = channel_enabled
        self._bindings_changed = bindings_changed
        self.service = service
        self._state = state
        self._messaging = messaging
        self._store = store
        self._environment = environment

    async def control(self, key: str | None, body: bytes) -> None:
        if self._protocol and isinstance(self._state, DurableChannelPush):
            if key in GENERATION_KEYS:
                await self._generation_command(key, body)
                return
            if key == AUTH_CHANGED_V2:
                event = AuthorizationChangedV2.model_validate_json(body)
                await self._state.accept(event.versioned_change())
                self._bindings_changed()
                return
            if key == READERS_RESPONSE_V2:
                response = ReadersResponseV2.model_validate_json(body)
                data = response.payload
                await self._state.readers(
                    response.correlationId,
                    data.serverId,
                    data.channelId,
                    data.usernames if isinstance(data, ReadersResolved) else None,
                    data.nextCursor if isinstance(data, ReadersResolved) else None,
                    epoch=response.generation,
                    revision=response.revision,
                )
                return
            if key == MEMBERSHIP_RESPONSE_V2:
                response = MembershipResponseV2.model_validate_json(body)
                data = response.payload
                await self._state.accept_memberships(
                    response.correlationId,
                    data.username,
                    data.serverIds if isinstance(data, MembershipResolved) else None,
                    epoch=response.generation,
                    revision=response.revision,
                )
                self._bindings_changed()
                return
        match key:
            case "server.channel.readers-response.notifications.v1":
                response = ReadersResponse.model_validate_json(body)
                data = response.payload
                await self.service.readers(
                    response.correlationId,
                    data.serverId,
                    data.channelId,
                    data.usernames if isinstance(data, ReadersResolved) else None,
                    data.nextCursor if isinstance(data, ReadersResolved) else None,
                )
            case "server.membership.user-servers-response.v1":
                response = MembershipResponse.model_validate_json(body)
                if isinstance(response.payload, MembershipResolved):
                    accepted = await self._state.accept_memberships(
                        response.correlationId,
                        response.payload.username,
                        response.payload.serverIds,
                    )
                    if accepted:
                        self._bindings_changed()
                elif isinstance(self._state, DurableChannelPush):
                    await self._state.accept_memberships(
                        response.correlationId, response.payload.username, None
                    )
            case "server.authorization.changed.v1":
                change = AuthorizationChanged.model_validate_json(body)
                if isinstance(self._state, DurableChannelPush):
                    permission_change = change.permission_change()
                    await self._state.apply_authorization_change(permission_change)
                    if permission_change.membership_users:
                        # On replay also wake the scheduler if the commit preceded a worker crash.
                        self._bindings_changed()
                else:
                    await self._state.invalidate(change.serverId, change.usernames)
                    if change.usernames:
                        self._bindings_changed()
            case "channel.deleted.v1":
                deleted = ChannelDeleted.model_validate_json(body)
                if isinstance(self._state, DurableChannelPush):
                    await self._state.apply_authorization_change(
                        AuthorizationChange(
                            deleted.eventId, deleted.serverId, (deleted.channelId,), ()
                        )
                    )
                else:
                    await self._state.invalidate(deleted.serverId, [])

    async def _generation_command(self, key: str, body: bytes) -> None:
        command = GenerationCommand.model_validate_json(body)
        if command.type + ".v2" != key:
            raise ValueError("Generation command type does not match routing")
        match key:
            case key if (
                key == GENERATION_ALLOCATE and command.operationKey and command.generation is None
            ):
                await self._protocol.allocate(command.eventId, command.operationKey)
            case key if key == GENERATION_ACTIVATE and command.operationKey and command.generation:
                await self._protocol.activate(
                    command.eventId, command.operationKey, command.generation
                )
            case key if (
                key == GENERATION_QUERY
                and command.operationKey is None
                and command.generation is None
            ):
                await self._protocol.describe(command.eventId)
            case _:
                raise ValueError("Invalid generation command")
        self._bindings_changed()
