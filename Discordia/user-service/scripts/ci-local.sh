#!/usr/bin/env bash
#
# Reproduce localmente los jobs de .github/workflows/ci.yml de user-service.
#
# Uso:
#   ./scripts/ci-local.sh [lint|test|contract|sast|all]...
#
# Ejemplos:
#   ./scripts/ci-local.sh              # corre los 4 jobs
#   ./scripts/ci-local.sh lint sast    # solo lint y SAST
#   ./scripts/ci-local.sh contract
#
# Variables opcionales:
#   CI_LOCAL_PG_PORT        puerto host de Postgres (default 55432)
#   CI_LOCAL_APP_PORT       puerto host del servicio (default 18080)
#   CI_LOCAL_MAX_EXAMPLES   --max-examples de Schemathesis (default 50)
#   CI_LOCAL_SEED           semilla fija de Schemathesis (default aleatoria)
#   CI_LOCAL_OASDIFF_IMAGE  imagen oasdiff (default tufin/oasdiff:latest)
#   CI_LOCAL_SCHEMATHESIS_IMAGE  imagen schemathesis (default schemathesis/schemathesis:stable)
#   CI_LOCAL_SEMGREP_IMAGE  imagen semgrep (default semgrep/semgrep)

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

PG_PORT="${CI_LOCAL_PG_PORT:-55432}"
APP_PORT="${CI_LOCAL_APP_PORT:-18080}"
MAX_EXAMPLES="${CI_LOCAL_MAX_EXAMPLES:-50}"
SEED="${CI_LOCAL_SEED:-}"
PG_CONTAINER="${CI_LOCAL_PG_CONTAINER:-discordia-ci-local-pg}"
OASDIFF_IMAGE="${CI_LOCAL_OASDIFF_IMAGE:-tufin/oasdiff:latest}"
SCHEMATHESIS_IMAGE="${CI_LOCAL_SCHEMATHESIS_IMAGE:-schemathesis/schemathesis:stable}"
SEMGREP_IMAGE="${CI_LOCAL_SEMGREP_IMAGE:-semgrep/semgrep}"

JWT_SECRET="${DISCORDIA_JWT_SECRET:-ci-discordia-jwt-secret-32-bytes-ok}"
INTERNAL_SECRET="${INTERNAL_IDENTITY_SECRET:-ci-internal-identity-secret-32-bytes}"
APP_LOG="target/app.log"

APP_PID=""
STARTED_PG=0

log() { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }
ok() { printf '\033[1;32mOK: %s\033[0m\n' "$*"; }

cleanup() {
  if [[ -n "$APP_PID" ]] && kill -0 "$APP_PID" 2>/dev/null; then
    kill -- "-$APP_PID" 2>/dev/null || kill "$APP_PID" 2>/dev/null || true
    wait "$APP_PID" 2>/dev/null || true
  fi
  if [[ "$STARTED_PG" -eq 1 ]]; then
    docker rm -f "$PG_CONTAINER" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

ensure_pg() {
  if docker inspect "$PG_CONTAINER" >/dev/null 2>&1; then
    if [[ "$(docker inspect -f '{{.State.Running}}' "$PG_CONTAINER" 2>/dev/null)" == "true" ]]; then
      return
    fi
    docker rm -f "$PG_CONTAINER" >/dev/null 2>&1 || true
  fi
  log "Postgres 18 en localhost:$PG_PORT"
  docker run -d --rm --name "$PG_CONTAINER" \
    -e POSTGRES_USER=discordia -e POSTGRES_PASSWORD=discordia -e POSTGRES_DB=discordia_user \
    -p "$PG_PORT:5432" \
    --health-cmd "pg_isready -U discordia" \
    --health-interval 2s --health-timeout 3s --health-retries 30 \
    postgres:18 >/dev/null
  STARTED_PG=1
  for _ in $(seq 1 40); do
    local status
    status="$(docker inspect -f '{{.State.Health.Status}}' "$PG_CONTAINER" 2>/dev/null || echo starting)"
    [[ "$status" == "healthy" ]] && return
    sleep 2
  done
  echo "Postgres no quedó healthy" >&2
  exit 1
}

job_lint() {
  log "lint: Spotless"
  ./mvnw spotless:check
  ok "lint"
}

job_test() {
  log "test: JUnit + JaCoCo (gate 70%)"
  ensure_pg
  DB_URL="jdbc:postgresql://localhost:$PG_PORT/discordia_user" \
    DB_USER=discordia DB_PASSWORD=discordia ./mvnw test
  log "build: imagen Docker"
  docker build -t discordia-user-service:local .
  ok "test + build"
}

job_sast() {
  log "sast: Semgrep (p/ci)"
  docker run --rm -v "$ROOT:/src" -w /src "$SEMGREP_IMAGE" \
    semgrep scan --config p/ci --metrics=off --error --timeout 180
  ok "sast"
}

job_contract() {
  log "contract: exportar especificación OpenAPI"
  ./mvnw -q -Djacoco.skip=true \
    -Dtest=OpenApiSpecificationExportIntegrationTest \
    -Dopenapi.output=target/openapi.json test

  log "contract: verificar que la spec versionada esté sincronizada (oasdiff)"
  docker run --rm -t \
    -v "$ROOT/docs/openapi:/base:ro" \
    -v "$ROOT/target:/revision:ro" \
    "$OASDIFF_IMAGE" \
    diff /base/openapi.json /revision/openapi.json -f text -o

  if git rev-parse --verify -q origin/main >/dev/null 2>&1; then
    log "contract: breaking changes vs origin/main (oasdiff)"
    if git show origin/main:docs/openapi/openapi.json > target/openapi-main.json 2>/dev/null; then
      docker run --rm -t -v "$ROOT/target:/specs:ro" "$OASDIFF_IMAGE" \
        breaking /specs/openapi-main.json /specs/openapi.json
    else
      echo "No hay especificación base en origin/main; se omite la comparación."
    fi
  else
    echo "No hay origin/main; se omite la comparación de breaking changes."
  fi

  ensure_pg
  start_app
  run_schemathesis
  ok "contract"
}

start_app() {
  log "Levantando user-service en http://localhost:$APP_PORT"
  DB_URL="jdbc:postgresql://localhost:$PG_PORT/discordia_user" \
    DB_USER=discordia DB_PASSWORD=discordia PORT="$APP_PORT" \
    INTERNAL_IDENTITY_SECRET="$INTERNAL_SECRET" \
    DISCORDIA_JWT_SECRET="$JWT_SECRET" \
    REDIS_URL="${REDIS_URL:-redis://localhost:6379}" \
    RABBITMQ_URL="${RABBITMQ_URL:-amqp://guest:guest@localhost:5672}" \
    PASSWORD_RECOVERY_FRONTEND_URL="${PASSWORD_RECOVERY_FRONTEND_URL:-http://localhost:8081/recover-password}" \
    GOOGLE_ALLOWED_CLIENT_IDS="${GOOGLE_ALLOWED_CLIENT_IDS:-}" \
    setsid ./mvnw -q spring-boot:run > "$APP_LOG" 2>&1 &
  APP_PID=$!
  for attempt in $(seq 1 60); do
    if curl -fsS "http://localhost:$APP_PORT/v3/api-docs/v1" >/dev/null 2>&1; then
      ok "servicio arriba"
      return
    fi
    if ! kill -0 "$APP_PID" 2>/dev/null; then
      echo "El servicio terminó antes de estar listo:" >&2
      cat "$APP_LOG"
      exit 1
    fi
    if [[ "$attempt" -eq 60 ]]; then
      echo "El servicio no respondió a tiempo:" >&2
      cat "$APP_LOG"
      exit 1
    fi
    sleep 3
  done
}

build_jwt() {
  JWT_SECRET="$JWT_SECRET" JWT_ISSUER="${JWT_ISSUER:-https://gateway.discordia.local}" python3 - <<'PY'
import base64
import hashlib
import hmac
import json
import os
import time

secret = os.environ["JWT_SECRET"].encode()
issuer = os.environ.get("JWT_ISSUER", "https://gateway.discordia.local")


def encode(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=")


header = encode(json.dumps({"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode())
now = int(time.time())
payload = encode(
    json.dumps(
        {"sub": "testuser", "iss": issuer, "iat": now, "exp": now + 3600},
        separators=(",", ":"),
    ).encode()
)
signing_input = header + b"." + payload
signature = encode(hmac.new(secret, signing_input, hashlib.sha256).digest())
print((signing_input + b"." + signature).decode())
PY
}

run_schemathesis() {
  log "contract: Schemathesis (max-examples=$MAX_EXAMPLES)"
  local token
  token="$(build_jwt)"
  local args=(
    run openapi.json
    --url "http://localhost:$APP_PORT"
    -H "Authorization: Bearer $token"
    --checks not_a_server_error,status_code_conformance,content_type_conformance,response_schema_conformance
    --max-examples "$MAX_EXAMPLES"
  )
  [[ -n "$SEED" ]] && args+=(--seed "$SEED")
  mkdir -p target
  docker run --rm --network host \
    --user "$(id -u):$(id -g)" \
    -v "$ROOT:/work" -w /work/target \
    "$SCHEMATHESIS_IMAGE" "${args[@]}"
}

if [[ $# -eq 0 ]]; then
  set -- all
fi

for job in "$@"; do
  case "$job" in
    all)
      job_lint
      job_test
      job_contract
      job_sast
      ;;
    lint) job_lint ;;
    test) job_test ;;
    contract) job_contract ;;
    sast) job_sast ;;
    *)
      echo "Job desconocido: $job (usar: lint|test|contract|sast|all)" >&2
      exit 2
      ;;
  esac
done

printf '\n\033[1;32mTodos los jobs seleccionados pasaron.\033[0m\n'
