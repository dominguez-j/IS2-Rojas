"""Tareas periódicas del estado de actividad de esta réplica."""

import asyncio
import time

from app.adapter.inbound.web.presence_connections import LocalPresenceConnections
from app.application.service.presence import PresenceService
from app.core.logging import get_logger

log = get_logger()


class PresenceMaintenance:
    """Renueva las conexiones locales y revisa la agenda compartida.

    La renovación mantiene vigentes los sockets de esta réplica; si la réplica se cae, dejan de
    renovarse y vencen. La agenda la revisan todas las réplicas: la que retira un usuario de la
    agenda es la que lo recalcula y, si cambió, avisa.
    """

    def __init__(
        self,
        presence: PresenceService,
        connections: LocalPresenceConnections,
        *,
        refresh_seconds: float,
        sweep_seconds: float,
    ) -> None:
        self._presence = presence
        self._connections = connections
        self._refresh_seconds = refresh_seconds
        self._sweep_seconds = sweep_seconds

    async def run(self) -> None:
        last_refresh = 0.0
        while True:
            now = time.monotonic()
            if now - last_refresh >= self._refresh_seconds:
                last_refresh = now
                try:
                    await self._presence.refresh(self._connections.snapshot())
                except Exception:
                    log.warning("presence_refresh_failed", exc_info=True)
            try:
                await self._presence.sweep()
            except Exception:
                log.warning("presence_sweep_failed", exc_info=True)
            await asyncio.sleep(self._sweep_seconds)
