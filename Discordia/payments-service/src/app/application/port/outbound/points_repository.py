from typing import Protocol

from app.application.model.points import LedgerEntry, PointPackage


class PointPackageRepository(Protocol):
    """Catálogo de paquetes de puntos."""

    async def list_active(self) -> list[PointPackage]:
        """Paquetes a la venta, en el orden en que se muestran."""
        ...

    async def find_active(self, package_id: str) -> PointPackage | None: ...


class PointsLedgerRepository(Protocol):
    """Movimientos de puntos de cada usuario."""

    async def balance_of(self, username: str) -> int: ...

    async def history_of(self, username: str, *, limit: int) -> list[LedgerEntry]:
        """Movimientos más recientes primero."""
        ...
