from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from sqlalchemy import and_, or_, select, update
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import EmailDeliveryModel
from app.application.delivery import ClaimResult, ClaimStatus
from app.application.errors import LostDeliveryClaimError
from app.application.model.recovery_email import RecoveryEmailRequest


class SqlAlchemyDeliveryRepository:
    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    async def claim(self, request: RecoveryEmailRequest) -> ClaimResult:
        now = datetime.now(UTC)
        lease_until = now + timedelta(seconds=60)
        statement = (
            insert(EmailDeliveryModel)
            .values(
                delivery_id=uuid4(),
                message_id=request.message_id,
                correlation_id=request.username,
                recipient=request.recipient,
                template_id=request.template_id,
                template_version=request.template_version,
                expires_at=request.expires_at,
                status="SENDING",
                attempts=1,
                created_at=now,
                updated_at=now,
                lease_until=lease_until,
            )
            .on_conflict_do_update(
                index_elements=[EmailDeliveryModel.message_id],
                set_={
                    "status": "SENDING",
                    "attempts": EmailDeliveryModel.attempts + 1,
                    "updated_at": now,
                    "lease_until": lease_until,
                    "retry_after": None,
                },
                where=or_(
                    and_(
                        EmailDeliveryModel.status == "RETRY_PENDING",
                        or_(
                            EmailDeliveryModel.retry_after.is_(None),
                            EmailDeliveryModel.retry_after <= now,
                        ),
                    ),
                    and_(
                        EmailDeliveryModel.status == "SENDING",
                        or_(
                            EmailDeliveryModel.lease_until.is_(None),
                            EmailDeliveryModel.lease_until <= now,
                        ),
                    ),
                ),
            )
            .returning(EmailDeliveryModel.attempts)
        )
        async with self._session_factory.begin() as session:
            result = await session.execute(statement)
            attempt = result.scalar_one_or_none()
            if attempt is not None:
                return ClaimResult(ClaimStatus.ACQUIRED, attempt)
            status = await session.scalar(
                select(EmailDeliveryModel.status).where(
                    EmailDeliveryModel.message_id == request.message_id
                )
            )
        if status in {"SENT", "EXPIRED", "FAILED"}:
            return ClaimResult(ClaimStatus.FINISHED)
        return ClaimResult(ClaimStatus.BUSY)

    async def mark_sent(self, message_id: UUID, attempt: int, provider_message_id: str) -> None:
        statement = (
            update(EmailDeliveryModel)
            .where(
                EmailDeliveryModel.message_id == message_id,
                EmailDeliveryModel.status == "SENDING",
                EmailDeliveryModel.attempts == attempt,
            )
            .values(
                status="SENT",
                provider_message_id=provider_message_id,
                last_error_code=None,
                sent_at=datetime.now(UTC),
                updated_at=datetime.now(UTC),
                lease_until=None,
                retry_after=None,
            )
        )
        await self._update_owned(statement)

    async def mark_retry_pending(
        self, message_id: UUID, attempt: int, error_code: str, retry_after: datetime
    ) -> None:
        statement = (
            update(EmailDeliveryModel)
            .where(
                EmailDeliveryModel.message_id == message_id,
                EmailDeliveryModel.status == "SENDING",
                EmailDeliveryModel.attempts == attempt,
            )
            .values(
                status="RETRY_PENDING",
                last_error_code=error_code[:100],
                updated_at=datetime.now(UTC),
                lease_until=None,
                retry_after=retry_after,
            )
        )
        await self._update_owned(statement)

    async def mark_failed(self, message_id: UUID, attempt: int, error_code: str) -> None:
        statement = (
            update(EmailDeliveryModel)
            .where(
                EmailDeliveryModel.message_id == message_id,
                EmailDeliveryModel.status == "SENDING",
                EmailDeliveryModel.attempts == attempt,
            )
            .values(
                status="FAILED",
                last_error_code=error_code[:100],
                updated_at=datetime.now(UTC),
                lease_until=None,
                retry_after=None,
            )
        )
        await self._update_owned(statement)

    async def mark_expired(self, message_id: UUID, attempt: int) -> None:
        statement = (
            update(EmailDeliveryModel)
            .where(
                EmailDeliveryModel.message_id == message_id,
                EmailDeliveryModel.status == "SENDING",
                EmailDeliveryModel.attempts == attempt,
            )
            .values(
                status="EXPIRED",
                last_error_code=None,
                updated_at=datetime.now(UTC),
                lease_until=None,
                retry_after=None,
            )
        )
        await self._update_owned(statement)

    async def _update_owned(self, statement) -> None:
        async with self._session_factory.begin() as session:
            result = await session.execute(statement)
            if result.rowcount != 1:
                raise LostDeliveryClaimError("delivery attempt no longer owns the inbox row")
