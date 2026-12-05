"""Tests del cálculo y la propagación del estado de actividad."""

import pytest

from app.application.service.presence import MAX_QUERY_USERNAMES, PresenceService
from tests.support_presence import FakeStateSource, InMemoryPresenceStore, RecordingPublisher


class Clock:
    def __init__(self) -> None:
        self.now = 1_000.0

    def __call__(self) -> float:
        return self.now


def _service(store=None, source=None, publisher=None, clock=None):
    store = store or InMemoryPresenceStore()
    source = source or FakeStateSource({"ana": "ONLINE", "bruno": "ONLINE"})
    publisher = publisher or RecordingPublisher()
    clock = clock or Clock()
    service = PresenceService(
        store,
        source,
        publisher,
        connection_ttl_seconds=60,
        offline_grace_seconds=10,
        clock=clock,
    )
    return service, store, source, publisher, clock


@pytest.mark.asyncio
async def test_first_connection_announces_online_once() -> None:
    service, _, _, publisher, _ = _service()

    await service.connected("ana", "c1")
    await service.connected("ana", "c2")

    assert publisher.published == ["ana"]
    assert await service.statuses(["ana"]) == {"ana": "online"}


@pytest.mark.asyncio
async def test_disconnection_waits_the_grace_before_announcing_offline() -> None:
    service, _, _, publisher, clock = _service()
    await service.connected("ana", "c1")
    publisher.published.clear()

    await service.disconnected("ana", "c1")
    await service.sweep()
    assert publisher.published == []

    clock.now += 11
    await service.sweep()
    assert publisher.published == ["ana"]
    assert await service.statuses(["ana"]) == {"ana": "offline"}


@pytest.mark.asyncio
async def test_reconnecting_within_the_grace_is_not_a_disconnection() -> None:
    service, _, _, publisher, clock = _service()
    await service.connected("ana", "c1")
    publisher.published.clear()

    await service.disconnected("ana", "c1")
    clock.now += 3
    await service.connected("ana", "c2")
    clock.now += 20
    await service.sweep()

    assert publisher.published == []


@pytest.mark.asyncio
async def test_a_crashed_replica_stops_renewing_and_its_connections_expire() -> None:
    service, _, _, publisher, clock = _service()
    await service.connected("ana", "c1")
    publisher.published.clear()

    clock.now += 30
    await service.refresh([("ana", "c1")])
    clock.now += 61
    await service.sweep()

    assert publisher.published == ["ana"]
    assert await service.statuses(["ana"]) == {"ana": "offline"}


@pytest.mark.asyncio
async def test_chosen_state_changes_are_announced_only_when_visible() -> None:
    service, _, _, _, _ = _service()

    assert await service.state_changed("bruno", "DO_NOT_DISTURB") is None

    await service.connected("ana", "c1")
    assert await service.state_changed("ana", "DO_NOT_DISTURB") == "do-not-disturb"
    assert await service.state_changed("ana", "DO_NOT_DISTURB") is None
    assert await service.state_changed("ana", "HIDDEN") == "offline"
    assert await service.statuses(["ana"]) == {"ana": "offline"}


@pytest.mark.asyncio
async def test_unknown_state_is_fetched_once_and_failures_stay_offline() -> None:
    service, store, source, _, _ = _service(source=FakeStateSource({"ana": "IDLE"}))
    await store.add_connection("ana", "c1", 9_999)

    assert await service.statuses(["ana"]) == {"ana": "idle"}
    assert await service.statuses(["ana"]) == {"ana": "idle"}
    assert source.calls == ["ana"]

    failing, store, _, _, _ = _service(source=FakeStateSource(fail=True))
    await store.add_connection("ana", "c1", 9_999)
    assert await failing.statuses(["ana"]) == {"ana": "offline"}


@pytest.mark.asyncio
async def test_query_normalizes_and_caps_usernames() -> None:
    service, _, source, _, _ = _service()

    statuses = await service.statuses([" Ana ", "ana", ""] + [f"u{i:03d}" for i in range(150)])

    assert "ana" in statuses
    assert len(statuses) == MAX_QUERY_USERNAMES
    assert source.calls == []


@pytest.mark.asyncio
async def test_sweep_survives_a_failing_user() -> None:
    class FailingPublisher(RecordingPublisher):
        async def publish(self, username: str) -> None:
            if username == "ana":
                raise RuntimeError("broker caído")
            await super().publish(username)

    service, store, _, publisher, clock = _service(publisher=FailingPublisher())
    await store.add_connection("ana", "c1", 2_000)
    await store.add_connection("bruno", "c2", 2_000)
    await store.schedule_check("ana", 900)
    await store.schedule_check("bruno", 900)

    assert await service.sweep() == 2
    assert publisher.published == ["bruno"]
