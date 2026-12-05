from dataclasses import dataclass
from typing import Protocol
from uuid import UUID

from app.application.model.points import LedgerEntry, PointPackage
from app.application.model.purchase import CheckoutReturn, PointPurchase


@dataclass(frozen=True, slots=True)
class ListPointsHistoryCommand:
    username: str
    limit: int | None = None


class ListPointPackages(Protocol):
    async def execute(self) -> list[PointPackage]: ...


class GetPointsBalance(Protocol):
    async def execute(self, username: str) -> int: ...


class ListPointsHistory(Protocol):
    async def execute(self, command: ListPointsHistoryCommand) -> list[LedgerEntry]: ...


@dataclass(frozen=True, slots=True)
class CreatePurchaseCommand:
    username: str
    package_id: str
    idempotency_key: str
    return_to: CheckoutReturn = "web"


@dataclass(frozen=True, slots=True)
class CreatePurchaseResult:
    purchase: PointPurchase
    created: bool


class CreatePurchase(Protocol):
    async def execute(self, command: CreatePurchaseCommand) -> CreatePurchaseResult: ...


class GetPurchase(Protocol):
    async def execute(self, purchase_id: UUID, username: str) -> PointPurchase: ...


class RequestRefund(Protocol):
    async def execute(self, purchase_id: UUID, username: str) -> PointPurchase: ...


class ProcessPaymentNotification(Protocol):
    async def execute(self, payment_id: str) -> str: ...
