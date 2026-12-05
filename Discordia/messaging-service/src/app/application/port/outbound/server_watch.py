from typing import Protocol
from uuid import UUID


class ServerWatchAccess(Protocol):
    async def authorize_server_watch(self, server_id: UUID, username: str) -> None: ...


class ServerWatchBindings(Protocol):
    async def acquire(self, server_id: UUID) -> None: ...

    async def release(self, server_id: UUID) -> None: ...
