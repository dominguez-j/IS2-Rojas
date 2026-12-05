from dataclasses import dataclass
from typing import Protocol
from uuid import UUID


@dataclass(frozen=True, slots=True)
class PermissionPublication:
    event_id: UUID
    version: UUID
    routing_key: str
    body: dict


class PermissionProtocol(Protocol):
    async def allocate(self, request: UUID, operation: str) -> int: ...

    async def activate(self, request: UUID, operation: str, generation: int) -> int: ...

    async def describe(self, request: UUID) -> int: ...

    async def publications(self, limit: int) -> list[PermissionPublication]: ...

    async def confirm_publication(self, publication: PermissionPublication) -> None: ...
