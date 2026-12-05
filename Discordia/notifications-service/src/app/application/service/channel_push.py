from dataclasses import dataclass, replace
from typing import Protocol
from uuid import UUID, uuid4

from app.application.model.chat_push import ChannelMessagePush
from app.application.service.chat_push import SendChatPush


@dataclass(frozen=True, slots=True)
class AudienceLookup:
    server_id: UUID
    channel_id: UUID
    version: str
    flight: UUID
    readers: tuple[str, ...] = ()
    cursors: tuple[str, ...] = ()


class AudienceState(Protocol):
    async def version(self, server: UUID) -> str: ...
    async def current_audience(
        self, server: UUID, channel: UUID
    ) -> tuple[str, str, list[str] | None]: ...

    async def get(
        self, server: UUID, channel: UUID, version: str
    ) -> tuple[str, list[str] | None]: ...
    async def enqueue(self, lookup: AudienceLookup, event: ChannelMessagePush) -> int: ...
    async def remember(self, request_id: UUID, lookup: AudienceLookup) -> None: ...
    async def claim(self, request_id: UUID) -> AudienceLookup | None: ...
    async def discard(self, lookup: AudienceLookup) -> None: ...
    async def complete(self, lookup: AudienceLookup) -> list[ChannelMessagePush]: ...


class ReadersRequests(Protocol):
    async def readers(
        self, request: UUID, server: UUID, channel: UUID, cursor: str | None, *, epoch: int = 1
    ) -> None: ...


class ChannelPush:
    def __init__(self, state: AudienceState, bus: ReadersRequests, delivery: SendChatPush) -> None:
        self._state = state
        self._bus = bus
        self._delivery = delivery

    async def message(self, event: ChannelMessagePush) -> None:
        version, current, readers = await self._state.current_audience(
            event.server_id, event.channel_id
        )
        if version != current:
            return
        if readers is not None:
            await self._delivery.execute_channel(event, readers)
            return
        lookup = AudienceLookup(event.server_id, event.channel_id, version, uuid4())
        queued = await self._state.enqueue(lookup, event)
        if queued == 1:
            await self._request(lookup)
        elif queued == 2:
            current, readers = await self._state.get(event.server_id, event.channel_id, version)
            if readers is not None and version == current:
                await self._delivery.execute_channel(event, readers)

    async def _request(self, lookup: AudienceLookup) -> None:
        request_id = uuid4()
        await self._state.remember(request_id, lookup)
        try:
            await self._bus.readers(
                request_id,
                lookup.server_id,
                lookup.channel_id,
                lookup.cursors[-1] if lookup.cursors else None,
            )
        except Exception:
            await self._state.discard(lookup)
            raise

    async def readers(
        self,
        request_id: UUID,
        server_id: UUID,
        channel_id: UUID,
        readers: list[str] | None,
        cursor: str | None,
    ) -> None:
        lookup = await self._state.claim(request_id)
        if (
            lookup is None
            or (lookup.server_id, lookup.channel_id) != (server_id, channel_id)
            or lookup.version != await self._state.version(server_id)
        ):
            return
        if readers is None or (
            cursor is not None and (cursor in lookup.cursors or len(lookup.cursors) >= 100)
        ):
            await self._state.discard(lookup)
            return
        lookup = replace(lookup, readers=tuple(dict.fromkeys((*lookup.readers, *readers))))
        if cursor is not None:
            await self._request(replace(lookup, cursors=(*lookup.cursors, cursor)))
            return
        for event in await self._state.complete(lookup):
            if lookup.version != await self._state.version(server_id):
                break
            await self._delivery.execute_channel(event, list(lookup.readers))
