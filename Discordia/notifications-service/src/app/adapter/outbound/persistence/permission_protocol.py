from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from uuid import NAMESPACE_URL, UUID, uuid4, uuid5

from sqlalchemy import BigInteger, Boolean, String, Uuid, select, update
from sqlalchemy.dialects.postgresql import JSONB, insert
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker
from sqlalchemy.orm import Mapped, mapped_column

from app.adapter.outbound.persistence.models import Base
from app.application.port.outbound.permission_protocol import PermissionPublication
from app.application.port.outbound.push_permission_state import PermissionStateUnavailable

RESULT_KEY = "notifications.permissions.result.v2"
GENERATION_KEY = "notifications.permissions.generation-response.v2"


class PermissionEpochModel(Base):
    __tablename__ = "push_permission_epochs"
    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    assigned: Mapped[int] = mapped_column(BigInteger)
    adopted: Mapped[int] = mapped_column(BigInteger)


class EpochAssignmentModel(Base):
    __tablename__ = "push_permission_epoch_assignments"
    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    operation_key: Mapped[str] = mapped_column(String(160), primary_key=True)
    generation: Mapped[int] = mapped_column(BigInteger)


class ReaderRevisionModel(Base):
    __tablename__ = "push_permission_reader_revisions"
    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    server_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    generation: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    revision: Mapped[int] = mapped_column(BigInteger)


class PermissionObligationModel(Base):
    __tablename__ = "push_permission_obligations"
    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    event_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    generation: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    remaining: Mapped[dict[str, int]] = mapped_column(JSONB)


class PermissionOutboxModel(Base):
    __tablename__ = "push_permission_outbox"
    environment: Mapped[str] = mapped_column(String(64), primary_key=True)
    event_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    routing_key: Mapped[str] = mapped_column(String(128))
    body: Mapped[dict] = mapped_column(JSONB)
    version: Mapped[UUID] = mapped_column(Uuid)
    published: Mapped[bool] = mapped_column(Boolean)


class PermissionProtocolStore:
    def __init__(self, sessions: async_sessionmaker[AsyncSession], environment: str) -> None:
        self._sessions = sessions
        self.environment = environment

    async def lock(self, session: AsyncSession, *, write: bool = False) -> PermissionEpochModel:
        key = self.environment
        await session.execute(
            insert(PermissionEpochModel)
            .values(environment=key, assigned=1, adopted=1)
            .on_conflict_do_nothing()
        )
        return await session.get(PermissionEpochModel, key, with_for_update={"read": not write})

    async def allocate(self, request: UUID, operation: str) -> int:
        async with self.transaction() as session:
            epoch = await self.lock(session, write=True)
            assignment = await session.get(EpochAssignmentModel, (self.environment, operation))
            if assignment is None:
                epoch.assigned += 1
                assignment = EpochAssignmentModel(
                    environment=self.environment, operation_key=operation, generation=epoch.assigned
                )
                session.add(assignment)
            await self._generation_result(
                session, request, "allocated", epoch, assignment.generation
            )
            return assignment.generation

    async def activate(self, request: UUID, operation: str, generation: int) -> int:
        async with self.transaction() as session:
            epoch = await self.lock(session, write=True)
            assignment = await session.get(EpochAssignmentModel, (self.environment, operation))
            if assignment is None or assignment.generation != generation:
                status = "unassigned"
            elif generation < epoch.adopted:
                status = "GENERACION_PASADA"
            else:
                epoch.adopted = generation
                status = "activated"
            await self._generation_result(session, request, status, epoch, generation)
            return epoch.adopted

    async def describe(self, request: UUID) -> int:
        async with self.transaction() as session:
            epoch = await self.lock(session)
            await self._generation_result(session, request, "current", epoch, epoch.adopted)
            return epoch.adopted

    async def _generation_result(
        self,
        session: AsyncSession,
        request: UUID,
        status: str,
        epoch: PermissionEpochModel,
        generation: int,
    ) -> None:
        await self.enqueue(
            session,
            GENERATION_KEY,
            request,
            status,
            {
                "status": status,
                "generation": generation,
                "adoptedGeneration": epoch.adopted,
            },
        )

    async def result(
        self,
        session: AsyncSession,
        event_id: UUID,
        generation: int,
        adopted: int,
        status: str,
    ) -> None:
        await self.enqueue(
            session,
            RESULT_KEY,
            event_id,
            f"{generation}:{status}",
            {
                "status": status,
                "generation": generation,
                "adoptedGeneration": adopted,
            },
        )

    async def enqueue(
        self,
        session: AsyncSession,
        key: str,
        correlation: UUID,
        identity: str,
        payload: dict,
    ) -> None:
        event_id = uuid5(NAMESPACE_URL, f"{self.environment}/{key}/{correlation}/{identity}")
        version = uuid4()
        body = {
            "eventId": str(event_id),
            "version": 2,
            "source": "notifications",
            "correlationId": str(correlation),
            "type": key.removesuffix(".v2"),
            "payload": payload,
        }
        insert_row = insert(PermissionOutboxModel).values(
            environment=self.environment,
            event_id=event_id,
            routing_key=key,
            body=body,
            version=version,
            published=False,
        )
        await session.execute(
            insert_row.on_conflict_do_update(
                index_elements=["environment", "event_id"],
                set_={"published": False, "version": version, "body": body},
            )
        )

    async def publications(self, limit: int) -> list[PermissionPublication]:
        row = PermissionOutboxModel
        async with self.transaction() as session:
            matches = await session.scalars(
                select(row)
                .where(row.environment == self.environment, row.published.is_(False))
                .order_by(row.event_id)
                .limit(limit)
            )
            return [
                PermissionPublication(item.event_id, item.version, item.routing_key, item.body)
                for item in matches
            ]

    async def confirm_publication(self, publication: PermissionPublication) -> None:
        row = PermissionOutboxModel
        async with self.transaction() as session:
            await session.execute(
                update(row)
                .where(
                    row.environment == self.environment,
                    row.event_id == publication.event_id,
                    row.version == publication.version,
                )
                .values(published=True)
            )

    @asynccontextmanager
    async def transaction(self) -> AsyncIterator[AsyncSession]:
        try:
            async with self._sessions.begin() as session:
                yield session
        except SQLAlchemyError as error:
            raise PermissionStateUnavailable from error
