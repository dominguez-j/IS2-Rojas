"""Tests del fallback batch de revocaciones de sesión."""

from uuid import UUID, uuid4

import pytest

from app.adapter.inbound.web.session_revocation_sweeper import SessionRevocationSweeper


class FakeRegistry:
    def __init__(self, session_ids: list[UUID]) -> None:
        self._session_ids = session_ids
        self.revoked: list[UUID] = []

    async def session_ids(self) -> list[UUID]:
        return list(self._session_ids)

    async def revoke_session(self, session_id: UUID) -> int:
        self.revoked.append(session_id)
        return 1


class FakeStore:
    def __init__(self, revoked: set[UUID]) -> None:
        self._revoked = revoked
        self.checked: list[list[UUID]] = []

    async def revoked_among(self, session_ids: list[UUID]) -> set[UUID]:
        self.checked.append(list(session_ids))
        return self._revoked


@pytest.mark.asyncio
async def test_sweeps_only_the_sessions_revoked_in_redis() -> None:
    first, second, third = uuid4(), uuid4(), uuid4()
    registry = FakeRegistry([first, second, third])
    store = FakeStore({second, third})
    sweeper = SessionRevocationSweeper(registry, store, interval_seconds=300)  # type: ignore[arg-type]

    closed = await sweeper.sweep_once()

    assert store.checked == [[first, second, third]]
    assert sorted(registry.revoked) == sorted([second, third])
    assert closed == 2


@pytest.mark.asyncio
async def test_does_not_query_redis_without_connections() -> None:
    registry = FakeRegistry([])
    store = FakeStore(set())
    sweeper = SessionRevocationSweeper(registry, store, interval_seconds=300)  # type: ignore[arg-type]

    assert await sweeper.sweep_once() == 0
    assert store.checked == []


def test_rejects_a_non_positive_interval() -> None:
    with pytest.raises(ValueError, match="intervalo"):
        SessionRevocationSweeper(  # type: ignore[arg-type]
            FakeRegistry([]),
            FakeStore(set()),
            interval_seconds=0,
        )
