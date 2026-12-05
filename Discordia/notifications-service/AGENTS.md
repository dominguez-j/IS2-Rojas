# AGENTS.md — Discordia Notifications Service

## Propósito

Este repositorio contiene el microservicio asíncrono de notificaciones de Discordia. Consume
comandos desde LavinMQ administrado por CloudAMQP y ejecuta entregas mediante proveedores
externos. Expone una API HTTP autenticada para registrar instalaciones push. La
API recibe el principal autenticado por Gateway mediante cabeceras internas.
La validación del corte desplegado y los ajustes IAM siguen pendientes.

Estas reglas aplican a todo el repositorio. Antes de cambiar arquitectura o contratos, consultar
`docs/architecture.md`, `docs/development-guidelines.md` y los ADR de `docs/adr/`.

## Antes de modificar código

1. Leer `README.md`, `docs/architecture.md` y los ADR relacionados.
2. Inspeccionar la implementación y los cambios sin commitear; preservar trabajo ajeno.
3. Reutilizar los patrones existentes y realizar el cambio mínimo necesario.
4. No inventar exchanges, routing keys, colas, eventos o dependencias entre servicios.
5. No agregar tecnologías ni dependencias sin una necesidad concreta.
6. Mantener actualizados código, tests, configuración y documentación afectados por el cambio.

## Stack y ejecución

- Python 3.13+.
- FastStream `rabbit` sobre `aio-pika`/AMQP 0-9-1, conectado a LavinMQ.
- Uvicorn y FastAPI para el registro HTTP, con los probes internos de FastStream.
- Pydantic Settings para configuración.
- structlog para logs estructurados.
- `uv` para dependencias y ejecución.
- pytest, pytest-asyncio, pytest-cov y Ruff.
- Docker y Cloud Run Service.
- PostgreSQL con SQLAlchemy 2 async y asyncpg para el inbox de entregas.

No usar `pip`, Poetry ni otro gestor como flujo principal. `uv.lock` debe permanecer versionado y
sincronizado con `pyproject.toml`.

## Arquitectura

El código vive en `src/app/` y sigue arquitectura hexagonal:

```text
src/app/
├── application/             # Puertos, servicios de aplicación y políticas
│   └── model/               # Modelos e invariantes cuando sean necesarios
├── adapter/
│   ├── inbound/             # AMQP y ASGI operativo
│   └── outbound/            # Persistencia, mensajería e integraciones
├── configuration/           # Construcción y conexión de dependencias
├── core/                    # Configuración, logging y componentes transversales
└── main.py                  # Composition root ejecutable
```

Reglas obligatorias:

- `domain` no importa FastStream, Pydantic, SQLAlchemy ni clientes externos.
- `application` define puertos de entrada y salida e implementa los de entrada; no importa
  adaptadores;
- los adaptadores de salida implementan los puertos de salida de aplicación;
- los contratos Pydantic de mensajería viven en `adapter/inbound/messaging`;
- los subscribers validan, traducen y delegan al puerto de entrada; un traductor adicional en
  el adaptador se crea solo si el mapeo lo justifica;
- la coordinación de ack, retry y descarte pertenece al adaptador de entrada;
- la configuración y el wiring pertenecen a `configuration` o `main.py`;
- la inyección de FastStream, si se usa, queda confinada al adaptador o al composition root;
- usar `inbound`/`outbound`; no crear carpetas llamadas `in`/`out`, porque `in` es palabra
  reservada en Python.

No imponer DDD, CQRS ni capas duplicadas. Seguir los límites y criterios de
`docs/development-guidelines.md`; no crear modelos de dominio o interfaces sin una colaboración
real.

## LavinMQ y FastStream

- Leer [ADR 0004](docs/adr/0004-lavinmq-cloudamqp.md) antes de cambiar la topología: se
  conservan argumentos de RabbitMQ quorum por compatibilidad futura, sin atribuirles garantías
  en LavinMQ. No quitarlos sin una nueva decisión.

- FastStream es un detalle del adaptador; no filtrar sus tipos hacia dominio o aplicación.
- Mantener contratos versionados y documentados con AsyncAPI.
- Usar colas y exchanges durables, mensajes persistentes, publisher confirms y ack manual.
- Confirmar solo después de completar y persistir el resultado requerido.
- Diseñar consumidores idempotentes: LavinMQ puede redeliver mensajes.
- La política vigente de `password-recovery` está en `docs/message-delivery.md`: cuatro intentos,
  esperas de 1, 2 y 4 minutos y corte un minuto antes de `expires_at`.
- Usar colas de retry para errores del proveedor; el requeue inmediato queda como resguardo ante
  fallos de infraestructura. Sin DLX en la cola principal, LavinMQ descarta al agotar
  `x-delivery-limit`; observar este riesgo.
- Según [ADR 0005](docs/adr/0005-discard-terminal-email.md), confirmar contratos inválidos sin
  inbox y registrar `FAILED` antes del ack para fallos terminales. No declarar ni publicar en DLQ.
- Configurar prefetch y concurrencia explícitamente según la capacidad downstream.
- No registrar cuerpos completos, credenciales ni datos personales innecesarios.

No declarar una nueva topología hasta que el contrato haya sido acordado con sus productores.

## Async

- Usar `async`/`await` para I/O y conservar el event loop sin operaciones bloqueantes.
- Elegir clientes asíncronos para broker, base de datos y proveedores.
- No convertir funciones puras en async.
- No crear tareas huérfanas con `asyncio.create_task`.
- Toda concurrencia debe estar acotada y respetar graceful shutdown.
- Manejar `SIGTERM`: detener consumo, resolver o liberar mensajes en curso y cerrar conexiones.

## Configuración y seguridad

- Cargar configuración mediante Pydantic Settings y variables de entorno.
- Secretos reales pertenecen a Secret Manager; nunca al repositorio ni a logs.
- Usar `amqps://` y validar certificado y hostname en ambientes desplegados.
- No desactivar TLS o validaciones para resolver problemas de conectividad.
- La service account y las credenciales del broker deben tener mínimo privilegio.
- Los endpoints `/internal/*` son operativos y no deben publicarse mediante el API Gateway.

## Persistencia

- usar SQLAlchemy 2 async y asyncpg;
- acceder únicamente a la base propiedad de este servicio;
- gestionar cambios con migraciones;
- aplicar `message_id` único para idempotencia;
- no almacenar secretos ni cuerpos renderizados innecesarios;
- definir retención para datos personales.

## Logging y observabilidad

- Usar structlog, nunca `print`, para información operativa.
- Incluir cuando corresponda `message_id`, `correlation_id`, `delivery_id` e intento.
- No registrar URI del broker completa, tokens, contraseñas ni contenidos sensibles.
- Evitar logs de alta cardinalidad o dentro de loops de consumo sin necesidad.

## Testing

- Agregar tests para todo comportamiento verificable.
- Priorizar tests unitarios de dominio y aplicación sin infraestructura.
- Usar `TestRabbitBroker` para el adaptador, pero complementarlo con integración LavinMQ real
  cuando se modifiquen ack, retry, descarte, reconexión o topología.
- No eliminar ni debilitar tests para hacer pasar un cambio.
- Mantener cobertura mínima del 70%.

## Calidad y comandos

Ruff define formato, imports y lint, con longitud máxima de 100 y objetivo Python 3.13.

Ejecutar desde WSL:

```bash
uv sync --locked
make test
make lint
uv run pre-commit run --all-files
docker build -t notifications-service:local .
```

Usar `make fmt` solamente cuando se pretende modificar formato. No introducir otro formatter o
linter sin una decisión explícita.

## Docker y Cloud Run

- Mantener una imagen base soportada y parcheada; evitar tags antiguos o imágenes con
  vulnerabilidades críticas conocidas.
- Fijar Python al patch elegido y `uv` a una versión reproducible.
- Ejecutar como usuario sin privilegios.
- No instalar compiladores ni herramientas de desarrollo en la imagen final.
- El destino es Cloud Run Service, con facturación por instancia y al menos una instancia activa. Ver [ADR 0007](docs/adr/0007-cloud-run-service.md).
- Startup/readiness comprueba inicialización y LavinMQ; liveness no debe fallar por una caída
  externa transitoria.

## Antes de finalizar

1. Ejecutar tests relacionados y cobertura.
2. Ejecutar `make lint` y los hooks pre-commit relevantes.
3. Verificar imports, configuración y sincronización de `uv.lock`.
4. Construir la imagen si se modificaron Dockerfile, dependencias o arranque.
5. Confirmar que no se agregaron secretos ni artefactos generados.
6. Revisar que el cambio respete arquitectura, contratos y responsabilidad del servicio.
7. Resumir cambios, verificaciones y supuestos pendientes.
