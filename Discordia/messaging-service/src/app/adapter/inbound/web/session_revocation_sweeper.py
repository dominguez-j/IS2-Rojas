"""Reconciliación periódica de sesiones revocadas para los WebSockets locales."""

import asyncio
from collections.abc import Sequence
from typing import Protocol
from uuid import UUID

from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.core.logging import get_logger

log = get_logger()


class RevokedSessionStore(Protocol):
    """Consulta por lotes qué sesiones están revocadas."""

    async def revoked_among(self, session_ids: Sequence[UUID]) -> set[UUID]: ...


class SessionRevocationSweeper:
    """Fallback del camino por eventos: una consulta por proceso, no por conexión.

    Cubre los eventos perdidos por una caída del broker, una desconexión de la instancia o una
    falla de publicación del Gateway. Corre solo si el camino por eventos está habilitado.
    """

    def __init__(
        self,
        registry: ConnectionRegistry,
        store: RevokedSessionStore,
        interval_seconds: float,
    ) -> None:
        if interval_seconds <= 0:
            raise ValueError("El intervalo del fallback debe ser mayor que cero")
        self._registry = registry
        self._store = store
        self._interval_seconds = interval_seconds

    async def run(self) -> None:
        while True:
            await asyncio.sleep(self._interval_seconds)
            try:
                await self.sweep_once()
            except asyncio.CancelledError:
                raise
            except Exception:
                # Redis caído no debe tumbar el servicio: el evento sigue siendo la vía principal.
                log.warning("session_revocation.fallback_failed", exc_info=True)

    async def sweep_once(self) -> int:
        session_ids = await self._registry.session_ids()
        if not session_ids:
            return 0
        revoked = await self._store.revoked_among(session_ids)
        closed = 0
        for session_id in revoked:
            closed += await self._registry.revoke_session(session_id)
        log.debug(
            "session_revocation.fallback_checked",
            sessions=len(session_ids),
            revoked=len(revoked),
            sockets_closed=closed,
        )
        return closed
