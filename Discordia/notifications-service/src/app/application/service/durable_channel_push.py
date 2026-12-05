from typing import Protocol
from uuid import UUID

from app.application.model.chat_push import ChannelMessagePush
from app.application.port.outbound.push_permission_state import (
    AuthorizationChange,
    PermissionChange,
    PermissionLookup,
    PermissionScope,
    PermissionStateUnavailable,
    PushPermissionState,
)
from app.application.service.channel_push import ReadersRequests
from app.application.service.chat_push import SendChatPush


class PermissionRequests(ReadersRequests, Protocol):
    async def memberships(self, request: UUID, username: str, *, epoch: int = 1) -> None: ...


class DurableChannelPush:
    def __init__(
        self, state: PushPermissionState, bus: PermissionRequests, delivery: SendChatPush
    ) -> None:
        self._state = state
        self._bus = bus
        self._delivery = delivery

    async def message(self, event: ChannelMessagePush) -> None:
        scope = PermissionScope.channel(event.server_id, event.channel_id)
        lookup = await self._state.admit(scope, event)
        await self._dispatch(lookup)
        if lookup.snapshot is not None:
            await self._delivery.execute_channel(event, list(lookup.snapshot))

    async def readers(
        self,
        request_id: UUID,
        server_id: UUID,
        channel_id: UUID,
        readers: list[str] | None,
        cursor: str | None,
        *,
        epoch: int = 1,
        revision: int | None = None,
    ) -> None:
        scope = PermissionScope.channel(server_id, channel_id)
        lookup = await self._state.resolve(scope, request_id, readers, cursor, revision, epoch)
        await self._dispatch(lookup)
        for event in lookup.pending:
            current = await self._state.current(scope)
            if current is None or current != lookup.snapshot:
                break
            await self._delivery.execute_channel(event, list(current))
            await self._state.delivered(scope, request_id, event.message_id)

    async def lookup_memberships(self, username: str) -> list[UUID] | None:
        lookup = await self._state.admit(PermissionScope.memberships(username))
        await self._dispatch(lookup)
        return [UUID(value) for value in lookup.snapshot] if lookup.snapshot is not None else None

    async def accept_memberships(
        self,
        request_id: UUID,
        username: str,
        servers: list[UUID] | None,
        *,
        epoch: int = 1,
        revision: int | None = None,
    ) -> bool:
        scope = PermissionScope.memberships(username)
        values = [str(server) for server in servers] if servers is not None else None
        lookup = await self._state.resolve(
            scope, request_id, values, revision=revision, epoch=epoch
        )
        await self._dispatch(lookup)
        return lookup.snapshot is not None

    async def accept(self, event: PermissionChange) -> None:
        for username in await self._state.accept(event):
            await self.lookup_memberships(username)

    async def apply_authorization_change(self, change: AuthorizationChange) -> None:
        await self._state.apply_authorization_change(change)

    async def _dispatch(self, lookup: PermissionLookup) -> None:
        request = lookup.request
        if request is None:
            return
        scope = request.scope
        version = {"epoch": request.epoch} if request.epoch > 1 else {}
        try:
            if scope.kind == "readers":
                await self._bus.readers(
                    request.request_id,
                    UUID(scope.owner),
                    UUID(scope.subject),
                    request.cursor,
                    **version,
                )
            else:
                await self._bus.memberships(request.request_id, scope.owner, **version)
        except Exception as error:
            # The admitted request stays pending for a replay of the triggering message/page.
            raise PermissionStateUnavailable from error
        await self._state.published(request)
