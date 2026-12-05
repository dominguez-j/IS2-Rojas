from contextlib import AbstractAsyncContextManager
from dataclasses import dataclass
from typing import Literal, Protocol
from uuid import UUID

BindingKind = Literal["dm", "server"]


@dataclass(frozen=True, slots=True)
class BindingEffect:
    kind: BindingKind
    target: str
    desired: bool
    version: UUID


@dataclass(frozen=True, slots=True)
class AccountBindingWork:
    username: str
    needs_memberships: bool


class BindingProjection(Protocol):
    def guard(self) -> AbstractAsyncContextManager[bool]: ...

    async def reconcile_account(self) -> AccountBindingWork | None: ...

    async def mark_account(self, username: str, *, refresh_memberships: bool = False) -> None: ...

    async def effects(self, limit: int) -> list[BindingEffect]: ...

    async def confirm_effect(self, effect: BindingEffect) -> None: ...
