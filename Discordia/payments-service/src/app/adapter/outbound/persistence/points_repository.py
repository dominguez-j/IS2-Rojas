from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import (
    PointPackageModel,
    PointPurchaseModel,
    PointsLedgerModel,
)
from app.application.model.points import LedgerEntry, PointPackage
from app.application.model.purchase import PURCHASE_APPROVED, REFUND_WINDOW


class SqlAlchemyPointPackageRepository:
    """Implementación PostgreSQL del catálogo de paquetes."""

    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def list_active(self) -> list[PointPackage]:
        statement = (
            select(PointPackageModel)
            .where(PointPackageModel.active.is_(True))
            .order_by(PointPackageModel.sort_order, PointPackageModel.id)
        )
        async with self._sessions() as session:
            rows = (await session.scalars(statement)).all()
        return [
            PointPackage(
                id=row.id,
                points=row.points,
                price_cents=row.price_cents,
                currency=row.currency,
            )
            for row in rows
        ]

    async def find_active(self, package_id: str) -> PointPackage | None:
        statement = select(PointPackageModel).where(
            PointPackageModel.id == package_id, PointPackageModel.active.is_(True)
        )
        async with self._sessions() as session:
            row = await session.scalar(statement)
        if row is None:
            return None
        return PointPackage(
            id=row.id, points=row.points, price_cents=row.price_cents, currency=row.currency
        )


class SqlAlchemyPointsLedgerRepository:
    """Implementación PostgreSQL del libro de movimientos de puntos."""

    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def balance_of(self, username: str) -> int:
        statement = select(func.coalesce(func.sum(PointsLedgerModel.points), 0)).where(
            PointsLedgerModel.username == username
        )
        async with self._sessions() as session:
            return int(await session.scalar(statement) or 0)

    async def history_of(self, username: str, *, limit: int) -> list[LedgerEntry]:
        # La acreditación de una compra trae hasta cuándo se puede reembolsar; el resto de los
        # movimientos de esa compra (reembolso y compensación) no.
        statement = (
            select(PointsLedgerModel, PointPurchaseModel)
            .outerjoin(
                PointPurchaseModel,
                (PointPurchaseModel.id == PointsLedgerModel.purchase_id)
                & (PointsLedgerModel.reason == "purchase")
                & (PointPurchaseModel.status == PURCHASE_APPROVED),
            )
            .where(PointsLedgerModel.username == username)
            .order_by(PointsLedgerModel.created_at.desc(), PointsLedgerModel.id.desc())
            .limit(limit)
        )
        async with self._sessions() as session:
            rows = (await session.execute(statement)).all()
        return [
            LedgerEntry(
                id=entry.id,
                points=entry.points,
                reason=entry.reason,
                package_id=entry.package_id,
                created_at=entry.created_at,
                purchase_id=entry.purchase_id,
                refundable_until=(
                    None if purchase is None else purchase.created_at + REFUND_WINDOW
                ),
            )
            for entry, purchase in rows
        ]
