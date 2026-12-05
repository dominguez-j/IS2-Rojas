from datetime import UTC, datetime
from unittest.mock import AsyncMock
from uuid import uuid4

from app.adapter.inbound.messaging import session_revoked
from app.adapter.inbound.messaging.session_revoked import SessionRevocationConsumer
from app.adapter.inbound.messaging.topology import session_revocation_topology
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable
from app.core.config import Settings

EVENT_ID = uuid4()
SESSION_ID = uuid4()
OCCURRED_AT = datetime(2026, 11, 12, 14, tzinfo=UTC)
EVENT = (
    f'{{"event_id":"{EVENT_ID}","session_id":"{SESSION_ID}",'
    f'"occurred_at":"{OCCURRED_AT.isoformat()}"}}'
).encode()


async def test_session_revocation_consumer_commits_before_ack() -> None:
    service = AsyncMock()
    message = AsyncMock()
    message.headers = {}

    async def revoke(*_args) -> int:
        message.ack.assert_not_awaited()
        return 2

    service.revoke_session.side_effect = revoke
    topology = session_revocation_topology(Settings())
    consumer = SessionRevocationConsumer(AsyncMock(), topology, lambda: service)

    await consumer.process(EVENT, message)

    service.revoke_session.assert_awaited_once_with(SESSION_ID, OCCURRED_AT)
    consumer._broker.publish.assert_not_awaited()
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


async def test_malformed_event_is_acknowledged_without_changing_installs() -> None:
    service = AsyncMock()
    message = AsyncMock()
    consumer = SessionRevocationConsumer(
        AsyncMock(), session_revocation_topology(Settings()), lambda: service
    )

    await consumer.process(b'{"session_id":"invalid"}', message)

    service.revoke_session.assert_not_awaited()
    message.ack.assert_awaited_once()


async def test_database_error_requeues_the_event(monkeypatch) -> None:
    service = AsyncMock()
    service.revoke_session.side_effect = InstallationStoreUnavailable
    message = AsyncMock()
    monkeypatch.setattr(session_revoked, "sleep", AsyncMock())
    consumer = SessionRevocationConsumer(
        AsyncMock(), session_revocation_topology(Settings()), lambda: service
    )

    await consumer.process(EVENT, message)

    message.ack.assert_not_awaited()
    message.nack.assert_awaited_once_with(requeue=True)


async def test_replay_confirms_after_the_revoke_and_retries_a_lost_confirmation() -> None:
    service, message, broker = AsyncMock(), AsyncMock(), AsyncMock()
    message.headers = {"x-discordia-ns-confirm": True}
    service.revoke_session.side_effect = [1, None]
    topology = session_revocation_topology(Settings())
    consumer = SessionRevocationConsumer(broker, topology, lambda: service)

    async def publish(body, **kwargs) -> None:
        assert body == {"event_id": str(EVENT_ID), "session_id": str(SESSION_ID)}
        assert kwargs == {
            "exchange": topology.confirmation_exchange,
            "routing_key": "applied",
            "message_id": str(EVENT_ID),
            "mandatory": True,
            "persist": True,
        }
        assert service.revoke_session.await_count == broker.publish.await_count
        assert message.ack.await_count == broker.publish.await_count - 1
        if broker.publish.await_count == 1:
            raise ConnectionError

    broker.publish.side_effect = publish
    await consumer.process(EVENT, message)
    await consumer.process(EVENT, message)
    assert broker.publish.await_count == 2
    assert message.ack.await_count == 2
    message.nack.assert_not_awaited()
