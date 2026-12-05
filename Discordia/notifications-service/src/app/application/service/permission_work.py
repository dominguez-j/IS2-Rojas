from asyncio import Event, TaskGroup, sleep
from collections.abc import Awaitable, Callable
from time import time
from typing import Protocol

from app.application.port.outbound.binding_projection import BindingEffect, BindingProjection
from app.application.port.outbound.permission_protocol import (
    PermissionProtocol,
    PermissionPublication,
)
from app.application.recovery_windows import run_recovery_windows
from app.application.retry_policy import bounded_exponential_delay
from app.core.logging import get_logger

log = get_logger(__name__)
_BATCH = 100


class PermissionRecovery(Protocol):
    async def stage_window(self, kind: str) -> bool | None:
        """Return True on completion, None if already done, or False while leased."""
        ...


class PermissionWork:
    def __init__(
        self,
        projection: BindingProjection,
        protocol: PermissionProtocol,
        memberships: Callable[[str], Awaitable[object]],
        apply_binding: Callable[[BindingEffect], Awaitable[None]],
        publish: Callable[[PermissionPublication], Awaitable[None]],
        recovery: PermissionRecovery,
    ) -> None:
        self._projection = projection
        self._protocol = protocol
        self._memberships = memberships
        self._apply_binding = apply_binding
        self._publish = publish
        self._recovery = recovery
        self._ready = Event()

    def request(self) -> None:
        self._ready.set()

    async def drain(self) -> bool:
        async with self._projection.guard() as claimed:
            if not claimed:
                return False
            while True:
                accounts = 0
                while accounts < _BATCH and (work := await self._projection.reconcile_account()):
                    accounts += 1
                    if work.needs_memberships:
                        try:
                            await self._memberships(work.username)
                        except Exception:
                            await self._projection.mark_account(
                                work.username, refresh_memberships=True
                            )
                            raise
                effects = await self._projection.effects(_BATCH)
                for effect in effects:
                    await self._apply_binding(effect)
                    await self._projection.confirm_effect(effect)
                publications = await self._protocol.publications(_BATCH)
                for publication in publications:
                    await self._publish(publication)
                    await self._protocol.confirm_publication(publication)
                if accounts < _BATCH and len(effects) < _BATCH and len(publications) < _BATCH:
                    return True

    async def run(self) -> None:
        async with TaskGroup() as tasks:
            tasks.create_task(self._run_worker())
            for kind in ("bindings", "memberships"):
                tasks.create_task(self._run_recovery(kind))

    async def _run_recovery(self, kind: str) -> None:
        async def stage() -> bool | None:
            completed = await self._recovery.stage_window(kind)
            if completed:
                self.request()
                log.info("push.permissions.recovery_staged", kind=kind)
            return completed

        def on_error(error: Exception) -> None:
            log.warning(
                "push.permissions.recovery_failed", kind=kind, error_type=type(error).__name__
            )

        await run_recovery_windows(stage, on_error, clock=time, wait=sleep)

    async def _run_worker(self) -> None:
        self.request()
        delay = 0.25
        while True:
            await self._ready.wait()
            self._ready.clear()
            try:
                if await self.drain():
                    delay = 0.25
                    continue
            except Exception as error:
                log.warning("push.permissions.work_retry", error_type=type(error).__name__)
            self.request()
            await sleep(delay)
            delay = bounded_exponential_delay(delay, 30)
