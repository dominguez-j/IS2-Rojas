import os
import re
import subprocess
from collections.abc import Iterator
from contextlib import suppress
from dataclasses import dataclass
from pathlib import Path
from uuid import uuid4

import pytest

_CALL_FAILED = pytest.StashKey[bool]()
_ROOT = Path(__file__).resolve().parents[2]


@dataclass(frozen=True)
class NotificationStack:
    websockets: tuple[str, ...]
    amqp: str
    management: str


def pytest_addoption(parser: pytest.Parser) -> None:
    parser.addoption(
        "--notification-compose",
        action="store_true",
        help="Inicia un proyecto Compose de notificaciones por caso con Testcontainers.",
    )


@pytest.hookimpl(wrapper=True)
def pytest_runtest_makereport(item: pytest.Item, call: pytest.CallInfo):
    report = yield
    if report.when == "call":
        item.stash[_CALL_FAILED] = report.failed
    return report


@pytest.fixture
def notification_endpoints(
    request: pytest.FixtureRequest, monkeypatch: pytest.MonkeyPatch
) -> Iterator[tuple[str, str]]:
    if not request.config.getoption("--notification-compose"):
        ws_url = os.getenv("NOTIFICATION_TEST_WS_URL")
        amqp_url = os.getenv("NOTIFICATION_TEST_AMQP_URL")
        if not ws_url or not amqp_url:
            pytest.skip("Usar make test-notifications o configurar las URLs de prueba")
        yield ws_url, amqp_url
        return

    for stack in _compose_endpoints(request, monkeypatch):
        yield stack.websockets[0], stack.amqp


@pytest.fixture
def server_watch_endpoints(
    request: pytest.FixtureRequest, monkeypatch: pytest.MonkeyPatch
) -> Iterator[tuple[str, str, str]]:
    if not request.config.getoption("--notification-compose"):
        pytest.skip("Usar make test-notifications para iniciar el stub de Server Service")
    for stack in _compose_endpoints(request, monkeypatch, server_stub=True):
        yield stack.websockets[0], stack.amqp, stack.management


@pytest.fixture
def replicated_notification_stack(
    request: pytest.FixtureRequest, monkeypatch: pytest.MonkeyPatch
) -> Iterator[NotificationStack]:
    if not request.config.getoption("--notification-compose"):
        pytest.skip("Usar make test-notifications para iniciar tres réplicas reales de MS")
    yield from _compose_endpoints(request, monkeypatch, server_stub=True, replicas=3)


@pytest.fixture
def chat_push_stack(
    request: pytest.FixtureRequest, monkeypatch: pytest.MonkeyPatch
) -> Iterator[NotificationStack]:
    if not request.config.getoption("--notification-compose"):
        pytest.skip("Usar make test-notifications para verificar la publicación push de MS")
    yield from _compose_endpoints(request, monkeypatch, server_stub=True, chat_push=True)


def _compose_endpoints(
    request: pytest.FixtureRequest,
    monkeypatch: pytest.MonkeyPatch,
    *,
    server_stub: bool = False,
    replicas: int = 1,
    chat_push: bool = False,
) -> Iterator[NotificationStack]:
    from testcontainers.compose import DockerCompose

    project_name = f"notifications-test-{uuid4().hex[:12]}"
    monkeypatch.setenv("COMPOSE_PROJECT_NAME", project_name)
    for variable in ("HTTP", "AMQP", "LAVINMQ_UI"):
        monkeypatch.setenv(f"NOTIFICATIONS_{variable}_PORT", "0")

    compose_files = ["compose.notifications.yaml"]
    if server_stub:
        compose_files.append("tests/integration/compose.server-watch.yaml")
    if chat_push:
        compose_files.append("tests/integration/compose.chat-push.yaml")
    compose = DockerCompose(_ROOT, compose_file_name=compose_files, build=True)
    ready = False
    try:
        compose.start()
        if replicas > 1:
            # Primero arranca una instancia para inicializar el esquema compartido.
            # Las siguientes usan las mismas migraciones idempotentes sobre ese esquema.
            subprocess.run(
                [
                    *compose.compose_command_property,
                    "up",
                    "--no-build",
                    "--wait",
                    "--scale",
                    f"messaging={replicas}",
                ],
                cwd=_ROOT,
                check=True,
                capture_output=True,
            )
        containers = sorted(
            (
                container
                for container in compose.get_containers()
                if container.Service == "messaging"
            ),
            key=lambda container: container.Name,
        )
        ws_ports = [
            container.get_publisher(by_port=8080).normalize().PublishedPort
            for container in containers
        ]
        amqp_port = compose.get_service_port("lavinmq", 5672)
        ui_port = compose.get_service_port("lavinmq", 15672)
        if len(ws_ports) != replicas or not all(ws_ports) or not amqp_port or not ui_port:
            pytest.fail(f"Compose no publicó los puertos para {project_name}")
        ready = True
        yield NotificationStack(
            tuple(f"ws://127.0.0.1:{port}/api/v1/ws" for port in ws_ports),
            f"amqp://guest:guest@127.0.0.1:{amqp_port}/",
            f"http://127.0.0.1:{ui_port}",
        )
    finally:
        if not ready or request.node.stash.get(_CALL_FAILED, False):
            with suppress(Exception):
                logs = "\n".join(compose.get_logs())
                print(re.sub(r"(access_token=)[^\s&\"]+", r"\1[oculto]", logs))
        compose.stop()
