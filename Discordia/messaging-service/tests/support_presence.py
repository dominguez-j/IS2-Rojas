"""Dobles en memoria del estado de actividad compartido entre tests."""

from collections.abc import Iterable, Sequence


class InMemoryPresenceStore:
    def __init__(self) -> None:
        self.connections: dict[str, dict[str, float]] = {}
        self.chosen: dict[str, str] = {}
        self.published: dict[str, str] = {}
        self.checks: dict[str, float] = {}

    async def add_connection(self, username: str, connection_id: str, expires_at: float) -> None:
        self.connections.setdefault(username, {})[connection_id] = expires_at

    async def refresh_connections(
        self, connections: Sequence[tuple[str, str]], expires_at: float
    ) -> None:
        for username, connection_id in connections:
            self.connections.setdefault(username, {})[connection_id] = expires_at

    async def remove_connection(self, username: str, connection_id: str) -> None:
        self.connections.get(username, {}).pop(connection_id, None)

    async def connected(self, usernames: Iterable[str], now: float) -> dict[str, bool]:
        result = {}
        for name in usernames:
            live = {c: t for c, t in self.connections.get(name, {}).items() if t > now}
            self.connections[name] = live
            result[name] = bool(live)
        return result

    async def chosen_states(self, usernames: Iterable[str]) -> dict:
        return {name: self.chosen.get(name) for name in usernames}

    async def save_chosen_state(self, username: str, state) -> None:
        self.chosen[username] = state

    async def swap_published(self, username: str, status) -> str | None:
        previous = self.published.get(username)
        self.published[username] = status
        return previous

    async def schedule_check(self, username: str, at: float) -> None:
        self.checks[username] = at

    async def due_checks(self, now: float, limit: int) -> list[str]:
        due = [name for name, at in self.checks.items() if at <= now][:limit]
        for name in due:
            del self.checks[name]
        return due


class FakeStateSource:
    def __init__(self, states: dict | None = None, *, fail: bool = False) -> None:
        self.states = states or {}
        self.fail = fail
        self.calls: list[str] = []

    async def fetch(self, username: str):
        self.calls.append(username)
        if self.fail:
            raise RuntimeError("user-service caído")
        return self.states.get(username)


class RecordingPublisher:
    def __init__(self) -> None:
        self.published: list[str] = []

    async def publish(self, username: str) -> None:
        self.published.append(username)
