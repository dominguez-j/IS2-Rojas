# Notifications Service

Microservicio asíncrono de notificaciones de Discordia. Consume comandos desde LavinMQ
administrado por CloudAMQP y tiene como destino de despliegue Cloud Run Service.

El servicio utiliza Python 3.13, FastStream, FastAPI, SQLAlchemy async sobre `asyncpg` y `uv`.
Uvicorn sirve los probes internos y la API de
[registro de instalaciones push](docs/push-installations.md) con identidad aportada por
Gateway mediante cabeceras internas. GW autentica y comprueba revocación del usuario;
NS autoriza sus recursos sin Redis ni reautenticación de usuario. La verificación
del corte desplegado y los ajustes IAM siguen pendientes.

La primera capacidad implementada es el correo de recuperación de contraseña. El servicio
consume `email.send.v1`, registra cada `message_id` para tolerar redelivery y entrega mediante
SMTP asíncrono.

El contrato usa como `correlation_id` el username normalizado enviado por User Service.
La política de estados, reintentos e identificadores está en
[docs/message-delivery.md](docs/message-delivery.md).
Los contratos inválidos y fallos definitivos se descartan tras registrarse; no se crea una DLQ
de fallos terminales. Los reintentos demorados siguen usando TTL/DLX hacia el exchange de
comandos existente ([ADR 0005](docs/adr/0005-discard-terminal-email.md)).
El contrato AMQP está en [docs/asyncapi.yaml](docs/asyncapi.yaml).
La elección de LavinMQ y los argumentos de RabbitMQ aún presentes en la topología están en
[docs/adr/0004-lavinmq-cloudamqp.md](docs/adr/0004-lavinmq-cloudamqp.md).

## Documentación de push

- [Glosario](docs/glossary.md).
- [Plan de implementación de push sin Redis](docs/plans/plan-push-sin-redis.md).
- [Contrato vigente de canales](docs/channel-push.md).

## Organización

```text
src/app/
├── domain/                  # Modelos e invariantes si hacen falta
├── application/             # Puertos, servicios y políticas de procesamiento
├── adapter/
│   ├── inbound/messaging/   # Contrato, topología y consumidor AMQP
│   ├── inbound/web/         # Probes operativos
│   └── outbound/            # Persistencia, publicación e integraciones externas
├── core/                    # Configuración y logging transversal
└── main.py                  # Aplicación FastStream y ASGI
```

La arquitectura hexagonal está en [docs/architecture.md](docs/architecture.md) y las reglas
para evolucionarla en [docs/development-guidelines.md](docs/development-guidelines.md). No se
imponen DDD ni CQRS. Las decisiones relevantes están registradas en [docs/adr](docs/adr).

[Entorno QA efímero con Docker Compose](docs/qa-compose.md).

## Setup local

Requisitos:

- WSL o Linux;
- Python 3.13+;
- `uv`;
- una instancia AMQP 0-9-1 accesible; el destino de despliegue es LavinMQ;
- PostgreSQL para idempotencia y un servidor SMTP.

```bash
uv sync
cp .env.example .env
# Configurar RABBITMQ_URL, DATABASE_URL y SMTP_* en .env
make run
```

La aplicación escucha probes en:

- `GET /internal/livez`: el proceso y el event loop responden;
- `GET /internal/readyz`: el broker AMQP y PostgreSQL están disponibles.

## Comandos

| Comando | Qué hace |
|---|---|
| `make sync` | Instala exactamente las dependencias de `uv.lock` |
| `make lock` | Actualiza `uv.lock` desde `pyproject.toml` |
| `make run` | Ejecuta el worker y sus probes con recarga local |
| `make test` | Corre los tests con reporte de cobertura |
| `make lint` | Valida estilo y formato con Ruff |
| `make fmt` | Autoformatea y corrige lo que Ruff pueda arreglar solo |
| `make pre-commit` | Ejecuta todos los hooks sobre el repositorio |
| `make docker-build` | Construye la imagen local de producción |

`uv.lock` se versiona para que CI y Docker produzcan instalaciones reproducibles.

## Configuración

| Variable | Descripción | Valor local |
|---|---|---|
| `SERVICE_NAME` | Nombre usado en logs | `notifications-service` |
| `ENVIRONMENT` | Entorno lógico | `development` |
| `HOST` | Host de probes | `0.0.0.0` |
| `PORT` | Puerto de probes | `8080` |
| `LOG_LEVEL` | Nivel de logging | `INFO` |
| `RABBITMQ_URL` | URI AMQP/AMQPS del broker; nombre heredado válido para LavinMQ | broker local |
| `NOTIFICATIONS_EXCHANGE` | Exchange de comandos vigente | `notifications.commands` |
| `EMAIL_QUEUE` / `EMAIL_ROUTING_KEY` | Cola y routing key de entrada | `notifications.email.send.v1` / `email.send.v1` |
| `DATABASE_URL` | PostgreSQL propio del servicio | PostgreSQL local |
| `SMTP_HOST` / `SMTP_PORT` | Servidor de correo | `localhost:1025` |
| `SMTP_USERNAME` / `SMTP_PASSWORD` | Credenciales SMTP | vacías localmente |
| `SMTP_FROM_EMAIL` | Remitente del correo | `no-reply@discordia.local` |
| `PUSH_WEB_ENABLED` | Habilita entregas Web Push con VAPID | `false` |
| `WEB_PUSH_VAPID_PRIVATE_KEY` | Clave privada VAPID desde Secret Manager | vacía |
| `WEB_PUSH_VAPID_SUBJECT` | Contacto `mailto:` o URL incluido en VAPID | `mailto:admin@discordia.local` |

En Cloud Run, la URI y las credenciales deben provenir de Secret Manager. Nunca se debe
commitear un `.env` real.

## Pre-commit

```bash
uv sync
uv run pre-commit install
uv run pre-commit run --all-files
```

## Docker y despliegue

La imagen usa Python `3.13.15-slim-trixie`, instala dependencias desde `uv.lock` en una etapa de
build y ejecuta con un usuario sin privilegios. El destino es un Cloud Run Service.
La creación, el corte y la verificación están en el [procedimiento de despliegue](docs/cloud-run-service.md).
