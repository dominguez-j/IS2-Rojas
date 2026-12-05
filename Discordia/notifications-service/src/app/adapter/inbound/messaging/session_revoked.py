from asyncio import sleep, timeout
from collections.abc import Callable
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitMessage
from pydantic import AwareDatetime, BaseModel, ConfigDict, ValidationError

from app.adapter.inbound.messaging.raw_message import decode_raw
from app.adapter.inbound.messaging.topology import SessionRevocationTopology
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable
from app.application.service.push_installations import PushInstallations
from app.core.logging import get_logger

log = get_logger(__name__)


class SessionRevokedEvent(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    event_id: UUID
    session_id: UUID
    occurred_at: AwareDatetime


class SessionRevocationConsumer:
    def __init__(
        self,
        broker: RabbitBroker,
        topology: SessionRevocationTopology,
        service_provider: Callable[[], PushInstallations | None],
    ) -> None:
        self._broker = broker
        self._topology = topology
        self._service_provider = service_provider

    def register(self) -> None:
        @self._broker.subscriber(
            self._topology.queue,
            self._topology.exchange,
            ack_policy=AckPolicy.MANUAL,
            decoder=decode_raw,
            include_in_schema=False,
        )
        async def consume_session_revoked(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            event = SessionRevokedEvent.model_validate_json(body)
        except ValidationError:
            log.warning(
                "session.revocation.discarded", outcome="rejected", reason="INVALID_CONTRACT"
            )
            await message.ack()
            return

        try:
            service = self._service_provider()
            if service is None:
                raise InstallationStoreUnavailable
            affected = await service.revoke_session(event.session_id, event.occurred_at)
        except Exception as error:
            log.warning(
                "session.revocation.interrupted",
                outcome="retry",
                event_id=str(event.event_id),
                error_type=type(error).__name__,
            )
            # Keep the durable delivery queued while limiting the retry rate during an outage.
            await sleep(2)
            await message.nack(requeue=True)
            return

        if affected is None:
            log.debug(
                "session.revocation.duplicate", event_id=str(event.event_id), outcome="ignored"
            )
        else:
            log.info(
                "session.revocation.applied",
                event_id=str(event.event_id),
                outcome="success",
                installations_deactivated=affected,
            )
        if message.headers.get("x-discordia-ns-confirm") is True:
            await self._confirm_to_gateway(event)
        await message.ack()

    async def _confirm_to_gateway(self, event: SessionRevokedEvent) -> None:
        try:
            async with timeout(2):
                confirmed = await self._broker.publish(
                    {"event_id": str(event.event_id), "session_id": str(event.session_id)},
                    exchange=self._topology.confirmation_exchange,
                    routing_key="applied",
                    message_id=str(event.event_id),
                    mandatory=True,
                    persist=True,
                )
                if confirmed is False:
                    raise RuntimeError("NS revocation confirmation was rejected")
        except Exception as error:
            # GW still owns the pending task and will replay the revocation.
            log.warning(
                "session.revocation.confirmation_failed",
                event_id=str(event.event_id),
                error_type=type(error).__name__,
            )
