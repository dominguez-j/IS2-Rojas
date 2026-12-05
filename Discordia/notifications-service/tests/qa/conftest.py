import base64
import os
import re
import subprocess
from collections.abc import Iterator
from dataclasses import dataclass
from pathlib import Path
from secrets import token_bytes, token_urlsafe
from time import monotonic, sleep
from uuid import UUID, uuid4

import httpx
import pytest

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
SERVICES = {
    "ms": "messaging-service",
    "ss": "server-service",
    "us": "user-service",
    "vs": "voice-service",
}


def source_context(service: str, repository: str, workspace: Path) -> Path:
    prefix = f"QA_{service.upper()}"
    local = os.getenv(f"{prefix}_CONTEXT")
    url = os.getenv(f"{prefix}_REPO")
    branch = os.getenv(f"{prefix}_BRANCH", "chore/deploy-azure" if service == "vs" else "main")
    commit = os.getenv(f"{prefix}_COMMIT")
    if local and (url or commit or f"{prefix}_BRANCH" in os.environ):
        pytest.fail(f"Elegir {prefix}_CONTEXT o configuración Git")
    if local:
        context = Path(local).expanduser().resolve()
    else:
        context = workspace / service
        url = url or f"https://github.com/Discord-Orbs/{repository}.git"
        if commit and not re.fullmatch(r"[0-9a-fA-F]{40}", commit):
            pytest.fail(f"{prefix}_COMMIT requiere un SHA completo")
        subprocess.run(
            ["git", "clone", "--single-branch", "--branch", branch, "--", url, str(context)],
            check=True,
        )
        if commit:
            subprocess.run(
                ["git", "merge-base", "--is-ancestor", commit, "HEAD"], cwd=context, check=True
            )
            subprocess.run(["git", "checkout", "--detach", commit], cwd=context, check=True)
    if not (context / "Dockerfile").is_file():
        pytest.fail(f"No hay Dockerfile para {prefix} en {context}")
    revision = subprocess.run(
        ["git", "rev-parse", "HEAD"], cwd=context, capture_output=True, text=True
    )
    status = subprocess.run(
        ["git", "status", "--porcelain"], cwd=context, capture_output=True, text=True
    )
    origin = revision.stdout.strip() if revision.returncode == 0 else "sin Git"
    if status.returncode == 0 and status.stdout:
        origin += " (con cambios locales)"
    print(f"QA {service}: {origin}", flush=True)
    return context


@dataclass(frozen=True)
class QaStack:
    endpoints: dict[str, str]
    amqp: str
    management: str
    jwt_secret: str
    compose: tuple[str, ...]
    env: dict[str, str]

    @property
    def permission_postgres(self) -> bool:
        return True

    def permission_generation(self, server: str) -> str:
        return self._permission_sql(
            "SELECT generation FROM push_permission_generations"
            f" WHERE environment = 'qa' AND kind = 'readers' AND owner = '{UUID(server)}'"
        )

    def permission_invalidation(self, server: str, channel: str) -> str:
        return self._permission_sql(
            "SELECT generation || ':' || revision FROM push_permission_reader_revisions"
            f" WHERE environment = 'qa' AND server_id = '{UUID(server)}'"
            " ORDER BY generation DESC LIMIT 1"
        )

    def permission_snapshot(self, server: str, channel: str, generation: str) -> str:
        return self._permission_sql(
            "SELECT lookup.snapshot FROM push_permission_lookups AS lookup"
            " JOIN push_permission_generations AS scope USING (environment, kind, owner)"
            " WHERE lookup.environment = 'qa' AND lookup.kind = 'readers'"
            f" AND lookup.owner = '{UUID(server)}'"
            f" AND lookup.subject = '{UUID(channel)}' AND lookup.generation = scope.generation"
            " AND lookup.snapshot_expires_at > clock_timestamp() AND NOT lookup.suspect"
        )

    @staticmethod
    def _reader_lookup(server: str, channel: str) -> str:
        return (
            "environment = 'qa' AND kind = 'readers'"
            f" AND owner = '{UUID(server)}' AND subject = '{UUID(channel)}'"
        )

    def expire_permission_snapshot(self, server: str, channel: str, generation: str) -> None:
        self._permission_sql(
            "UPDATE push_permission_lookups SET snapshot_expires_at = clock_timestamp()"
            f" WHERE {self._reader_lookup(server, channel)}"
        )

    def permission_waiters(self, server: str, channel: str, generation: str) -> int:
        result = self._permission_sql(
            "SELECT count(*) FROM push_permission_lookups, LATERAL jsonb_object_keys(pending)"
            f" WHERE {self._reader_lookup(server, channel)} AND deadline > clock_timestamp()"
        )
        return int(result)

    def call_destinations(self, call_id: UUID) -> str:
        return self._permission_sql(
            "SELECT username || ':' || destination_id::text FROM push_call_delivery_attempts"
            f" WHERE environment = 'qa' AND call_id = '{call_id}'"
        )

    def _permission_sql(self, sql: str) -> str:
        return subprocess.check_output(
            [
                *self.compose,
                "exec",
                "-T",
                "postgres",
                "psql",
                "-U",
                "discordia",
                "-d",
                "qa_notifications",
                "-At",
                "-v",
                "ON_ERROR_STOP=1",
                "-c",
                sql,
            ],
            env=self.env,
            text=True,
        ).strip()

    def service(self, action: str, name: str) -> None:
        subprocess.run([*self.compose, action, name], env=self.env, check=True)
        if action == "start":
            address = subprocess.check_output(
                [*self.compose, "port", name, "8080"], env=self.env, text=True
            ).strip()
            self.endpoints[name] = f"http://{address}"

    def logs(self, service: str) -> str:
        return subprocess.check_output(
            [*self.compose, "logs", "--no-color", service], env=self.env, text=True
        )


def pytest_addoption(parser: pytest.Parser) -> None:
    parser.addoption("--qa-compose", action="store_true", help="Inicia el Compose efímero de NS.")


@pytest.fixture(scope="session")
def qa_stack(
    request: pytest.FixtureRequest, tmp_path_factory: pytest.TempPathFactory
) -> Iterator[QaStack]:
    if not request.config.getoption("--qa-compose"):
        pytest.skip("Ejecutar make test-qa para levantar la integración efímera")
    workspace = tmp_path_factory.mktemp("qa-sources")
    env = os.environ.copy()
    env.update(
        QA_PUSH_PERMISSION_V2_ENABLED="true",
        QA_JWT_SECRET=token_urlsafe(32),
        QA_INTERNAL_SECRET=token_urlsafe(32),
        QA_TOTP_KEY=base64.b64encode(token_bytes(32)).decode(),
    )
    for service, repository in SERVICES.items():
        env[f"QA_{service.upper()}_CONTEXT"] = str(source_context(service, repository, workspace))
    empty_env_file = workspace / "compose.env"
    empty_env_file.touch()
    compose = (
        "docker",
        "compose",
        "--env-file",
        str(empty_env_file),
        "-f",
        str(HERE / "compose.yaml"),
        "-p",
        f"ns-qa-{uuid4().hex[:12]}",
    )

    def run(*args: str, capture: bool = False, check: bool = True) -> subprocess.CompletedProcess:
        return subprocess.run(
            [*compose, *args],
            env=env,
            cwd=ROOT,
            check=check,
            capture_output=capture,
            text=True,
        )

    def port(service: str, internal: str) -> str:
        return run("port", service, internal, capture=True).stdout.strip().rsplit(":", 1)[-1]

    try:
        run("up", "--build", "--wait", "--wait-timeout", "180")
        endpoints = {name: f"http://127.0.0.1:{port(name, '8080')}" for name in ("ns", *SERVICES)}
        probes = {
            base + ("/internal/readyz" if name in {"ns", "ms"} else "/readyz")
            for name, base in endpoints.items()
        }
        deadline = monotonic() + 120
        while probes and monotonic() < deadline:
            for probe in tuple(probes):
                try:
                    if httpx.get(probe, timeout=2).is_success:
                        probes.remove(probe)
                except httpx.RequestError:
                    continue
            if probes:
                sleep(1)
        if probes:
            pytest.fail(f"Servicios QA sin readiness: {sorted(probes)}")
        yield QaStack(
            endpoints,
            f"amqp://guest:guest@127.0.0.1:{port('lavinmq', '5672')}/",
            f"http://127.0.0.1:{port('lavinmq', '15672')}",
            env["QA_JWT_SECRET"],
            compose,
            env,
        )
    except (subprocess.CalledProcessError, pytest.fail.Exception):
        run("ps", "-a", check=False)
        run("logs", "--no-color", "--tail", "80", check=False)
        raise
    finally:
        run("down", "--volumes", "--remove-orphans", check=False)


@pytest.fixture
def qa_id() -> str:
    """Cada caso usa cuentas, tokens y nombres que no colisionan con otros tests."""
    return uuid4().hex[:10]
