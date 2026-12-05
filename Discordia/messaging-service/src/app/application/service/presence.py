"""Calcula y propaga el estado de actividad visible de cada usuario."""

import time
from collections.abc import Callable, Iterable

from app.application.model.presence import (
    ChosenState,
    PresenceStatus,
    visible_status,
)
from app.application.port.outbound.presence import (
    PresencePublisher,
    PresenceStateSource,
    PresenceStore,
)
from app.core.logging import get_logger

log = get_logger()

MAX_QUERY_USERNAMES = 100


class PresenceService:
    """Un usuario está conectado mientras alguna réplica tenga un socket suyo vigente.

    Cada réplica renueva periódicamente sus conexiones; si se cae, vencen solas y la agenda las
    revisa. Al cerrar el último socket se espera un margen antes de avisar "desconectado", para
    que una reconexión (por ejemplo al renovar el token) no se vea como un corte. Solo se avisa
    cuando cambia el estado visible: el aviso es una invalidación y el cliente vuelve a consultar.
    """

    def __init__(
        self,
        store: PresenceStore,
        source: PresenceStateSource,
        publisher: PresencePublisher,
        *,
        connection_ttl_seconds: float,
        offline_grace_seconds: float,
        clock: Callable[[], float] = time.time,
    ) -> None:
        self._store = store
        self._source = source
        self._publisher = publisher
        self._ttl = connection_ttl_seconds
        self._grace = offline_grace_seconds
        self._clock = clock

    async def connected(self, username: str, connection_id: str) -> None:
        now = self._clock()
        await self._store.add_connection(username, connection_id, now + self._ttl)
        await self._store.schedule_check(username, now + self._ttl)
        await self._publish_if_changed(username)

    async def disconnected(self, username: str, connection_id: str) -> None:
        await self._store.remove_connection(username, connection_id)
        await self._store.schedule_check(username, self._clock() + self._grace)

    async def refresh(self, connections: list[tuple[str, str]]) -> None:
        """Renueva las conexiones locales y agenda su revisión por si la réplica se cae."""
        if not connections:
            return
        expires_at = self._clock() + self._ttl
        await self._store.refresh_connections(connections, expires_at)
        for username in {username for username, _ in connections}:
            await self._store.schedule_check(username, expires_at)

    async def state_changed(self, username: str, state: ChosenState) -> PresenceStatus | None:
        """Registra el estado elegido; devuelve el visible si cambió, para avisarlo."""
        await self._store.save_chosen_state(username, state)
        return await self._changed_status(username)

    async def sweep(self, limit: int = 200) -> int:
        """Revisa los usuarios agendados (desconexiones y conexiones vencidas)."""
        due = await self._store.due_checks(self._clock(), limit)
        for username in due:
            try:
                await self._publish_if_changed(username)
            except Exception:
                log.warning("presence_check_failed", username=username, exc_info=True)
        return len(due)

    async def statuses(self, usernames: Iterable[str]) -> dict[str, PresenceStatus]:
        names = list(dict.fromkeys(name.strip().lower() for name in usernames if name.strip()))
        names = names[:MAX_QUERY_USERNAMES]
        connected = await self._store.connected(names, self._clock())
        chosen = await self._chosen(name for name in names if connected.get(name))
        return {
            name: visible_status(connected.get(name, False), chosen.get(name)) for name in names
        }

    async def _changed_status(self, username: str) -> PresenceStatus | None:
        status = (await self.statuses([username]))[username]
        previous = await self._store.swap_published(username, status)
        # Sin aviso previo, "desconectado" es lo que el cliente ya supone.
        if previous == status or (previous is None and status == "offline"):
            return None
        return status

    async def _publish_if_changed(self, username: str) -> None:
        if await self._changed_status(username) is not None:
            await self._publisher.publish(username)

    async def _chosen(self, usernames: Iterable[str]) -> dict[str, ChosenState | None]:
        names = list(usernames)
        if not names:
            return {}
        chosen = await self._store.chosen_states(names)
        for name in names:
            if chosen.get(name) is not None:
                continue
            try:
                state = await self._source.fetch(name)
            except Exception:
                log.warning("presence_state_unavailable", username=name, exc_info=True)
                continue
            if state is not None:
                await self._store.save_chosen_state(name, state)
                chosen[name] = state
        return chosen
