from app.application.errors import InvalidHistoryQueryError
from app.application.model.points import LedgerEntry, PointPackage
from app.application.port.inbound.points import ListPointsHistoryCommand
from app.application.port.outbound.points_repository import (
    PointPackageRepository,
    PointsLedgerRepository,
)


class ListPointPackagesService:
    def __init__(self, packages: PointPackageRepository) -> None:
        self._packages = packages

    async def execute(self) -> list[PointPackage]:
        return await self._packages.list_active()


class GetPointsBalanceService:
    def __init__(self, ledger: PointsLedgerRepository) -> None:
        self._ledger = ledger

    async def execute(self, username: str) -> int:
        return await self._ledger.balance_of(username)


class ListPointsHistoryService:
    """Valida el límite y devuelve los movimientos más recientes del usuario."""

    def __init__(
        self,
        ledger: PointsLedgerRepository,
        *,
        default_limit: int,
        max_limit: int,
    ) -> None:
        self._ledger = ledger
        self._default_limit = default_limit
        self._max_limit = max_limit

    async def execute(self, command: ListPointsHistoryCommand) -> list[LedgerEntry]:
        limit = self._default_limit if command.limit is None else command.limit
        if limit < 1 or limit > self._max_limit:
            raise InvalidHistoryQueryError(f"El límite debe estar entre 1 y {self._max_limit}")
        return await self._ledger.history_of(command.username, limit=limit)
