from uuid import UUID, uuid4

from sqlalchemy import func, select, text, update
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import PointPurchaseModel, PointsLedgerModel
from app.application.model.purchase import (
    PURCHASE_APPROVED,
    PURCHASE_PENDING,
    PURCHASE_REFUND_PENDING,
    PURCHASE_REFUNDED,
    PURCHASE_REJECTED,
    REFUND_NOT_APPROVED,
    REFUND_POINTS_SPENT,
    REFUND_STARTED,
    PointPurchase,
)

_REASON_PURCHASE = "purchase"
_REASON_REFUND = "refund"
_REASON_REFUND_REVERTED = "refund_reverted"


class SqlAlchemyPurchaseRepository:
    """Implementación PostgreSQL de compras y de su acreditación en el libro de puntos."""

    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def create_if_absent(self, purchase: PointPurchase) -> tuple[PointPurchase, bool]:
        # Con dos pedidos simultáneos con la misma clave, uno inserta y el otro lee esa fila.
        statement = (
            insert(PointPurchaseModel)
            .values(
                id=purchase.id,
                username=purchase.username,
                idempotency_key=purchase.idempotency_key,
                package_id=purchase.package_id,
                points=purchase.points,
                price_cents=purchase.price_cents,
                currency=purchase.currency,
                status=purchase.status,
                checkout_url=purchase.checkout_url,
                created_at=purchase.created_at,
            )
            .on_conflict_do_nothing(constraint="uq_point_purchases_idempotency")
            .returning(PointPurchaseModel.id)
        )
        async with self._sessions() as session:
            inserted = await session.scalar(statement)
            await session.commit()
            row = await session.scalar(
                select(PointPurchaseModel).where(
                    PointPurchaseModel.username == purchase.username,
                    PointPurchaseModel.idempotency_key == purchase.idempotency_key,
                )
            )
        if row is None:
            raise RuntimeError("La compra no quedó persistida")
        return _to_purchase(row), inserted is not None

    async def find(self, purchase_id: UUID) -> PointPurchase | None:
        async with self._sessions() as session:
            row = await session.get(PointPurchaseModel, purchase_id)
        return None if row is None else _to_purchase(row)

    async def attach_checkout(self, purchase_id: UUID, checkout_url: str) -> None:
        async with self._sessions() as session:
            await session.execute(
                update(PointPurchaseModel)
                .where(PointPurchaseModel.id == purchase_id)
                .values(checkout_url=checkout_url, updated_at=func.now())
            )
            await session.commit()

    async def approve(self, purchase_id: UUID, payment_id: str) -> bool:
        async with self._sessions() as session, session.begin():
            # El bloqueo de la fila serializa notificaciones simultáneas del mismo pago; el índice
            # único de `points_ledger.purchase_id` es la red de seguridad si algo lo esquiva.
            row = await session.scalar(
                select(PointPurchaseModel)
                .where(PointPurchaseModel.id == purchase_id)
                .with_for_update()
            )
            # Solo se acredita una compra que todavía no se cobró: una ya aprobada, o en algún
            # paso del reembolso, recibe la misma notificación de pago aprobado sin cambios.
            if row is None or row.status not in (PURCHASE_PENDING, PURCHASE_REJECTED):
                return False
            row.status = PURCHASE_APPROVED
            row.provider_payment_id = payment_id
            row.updated_at = func.now()
            session.add(_ledger_entry(row, row.points, _REASON_PURCHASE))
        return True

    async def reject(self, purchase_id: UUID, payment_id: str) -> bool:
        async with self._sessions() as session:
            result = await session.execute(
                update(PointPurchaseModel)
                .where(
                    PointPurchaseModel.id == purchase_id,
                    PointPurchaseModel.status.in_([PURCHASE_PENDING, PURCHASE_REJECTED]),
                )
                .values(
                    status=PURCHASE_REJECTED,
                    provider_payment_id=payment_id,
                    updated_at=func.now(),
                )
            )
            await session.commit()
        return result.rowcount > 0

    async def start_refund(self, purchase_id: UUID) -> str:
        async with self._sessions() as session, session.begin():
            row = await session.scalar(
                select(PointPurchaseModel)
                .where(PointPurchaseModel.id == purchase_id)
                .with_for_update()
            )
            if row is None or row.status != PURCHASE_APPROVED:
                return REFUND_NOT_APPROVED
            # Serializa los movimientos del usuario hasta el commit: dos reembolsos simultáneos
            # de compras distintas no pueden aprobar los dos con el mismo saldo.
            await session.execute(
                text("SELECT pg_advisory_xact_lock(hashtext(:username))"),
                {"username": row.username},
            )
            balance = await session.scalar(
                select(func.coalesce(func.sum(PointsLedgerModel.points), 0)).where(
                    PointsLedgerModel.username == row.username
                )
            )
            if int(balance or 0) < row.points:
                return REFUND_POINTS_SPENT
            row.status = PURCHASE_REFUND_PENDING
            row.updated_at = func.now()
            session.add(_ledger_entry(row, -row.points, _REASON_REFUND))
        return REFUND_STARTED

    async def complete_refund(self, purchase_id: UUID) -> bool:
        async with self._sessions() as session:
            result = await session.execute(
                update(PointPurchaseModel)
                .where(
                    PointPurchaseModel.id == purchase_id,
                    PointPurchaseModel.status == PURCHASE_REFUND_PENDING,
                )
                .values(status=PURCHASE_REFUNDED, updated_at=func.now())
            )
            await session.commit()
        return result.rowcount > 0

    async def cancel_refund(self, purchase_id: UUID) -> bool:
        async with self._sessions() as session, session.begin():
            row = await session.scalar(
                select(PointPurchaseModel)
                .where(PointPurchaseModel.id == purchase_id)
                .with_for_update()
            )
            if row is None or row.status != PURCHASE_REFUND_PENDING:
                return False
            row.status = PURCHASE_APPROVED
            row.updated_at = func.now()
            session.add(_ledger_entry(row, row.points, _REASON_REFUND_REVERTED))
        return True


def _ledger_entry(row: PointPurchaseModel, points: int, reason: str) -> PointsLedgerModel:
    return PointsLedgerModel(
        id=uuid4(),
        username=row.username,
        points=points,
        reason=reason,
        package_id=row.package_id,
        purchase_id=row.id,
    )


def _to_purchase(row: PointPurchaseModel) -> PointPurchase:
    return PointPurchase(
        id=row.id,
        username=row.username,
        idempotency_key=row.idempotency_key,
        package_id=row.package_id,
        points=row.points,
        price_cents=row.price_cents,
        currency=row.currency,
        status=row.status,
        checkout_url=row.checkout_url,
        created_at=row.created_at,
        provider_payment_id=row.provider_payment_id,
    )
