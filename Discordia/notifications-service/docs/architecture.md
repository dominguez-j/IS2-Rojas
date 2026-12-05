# Arquitectura del servicio de notificaciones

## Estado

Implementado para `email.send.v1`, con pruebas de integración real pendientes. El broker
objetivo es LavinMQ en CloudAMQP. La topología conserva argumentos específicos de RabbitMQ
por compatibilidad futura, sin atribuirles garantías en LavinMQ. Ver
[ADR 0004](adr/0004-lavinmq-cloudamqp.md) y
[ADR 0005](adr/0005-discard-terminal-email.md).

## Objetivo y alcance

`notifications-service` recibe comandos de notificación mediante AMQP 0-9-1 y ejecuta la entrega
con un proveedor externo. Las entregas son asíncronas. El registro de instalaciones
push se realiza por HTTP.

El servicio:

- Consume comandos del broker de forma completamente asíncrona.
- Valida el contrato y ejecuta el caso de uso correspondiente.
- Aplica idempotencia y reintentos limitados; usa dead-lettering solo para devolver retries.
- Conserva el estado mínimo necesario para auditar intentos y evitar reenvíos conocidos.
- Delega la entrega a un proveedor de correo mediante un puerto de salida.
- Expone el [registro HTTP de instalaciones push](push-installations.md) detrás de IAM.
  Gateway aporta el principal mediante cabeceras internas según el
  [ADR 0009](adr/0009-gateway-user-identity.md); el corte desplegado está pendiente.


## Contexto del sistema

CloudAMQP administra una instancia LavinMQ. `notifications-service` establece una
conexión saliente AMQPS desde Cloud Run hacia el endpoint público o privado que ofrezca ese
proveedor; Google Cloud no hospeda ni administra el broker.

Gateway queda fuera del camino de entrega asíncrona. Los
productores publican en LavinMQ y el servicio consume desde allí. Los endpoints operativos no
deben registrarse como rutas públicas del gateway.

## Decisiones principales

### FastStream y aio-pika sobre LavinMQ

Se utiliza FastStream con su integración llamada `rabbit`, implementada sobre `aio-pika`,
para conectarse mediante AMQP 0-9-1 a LavinMQ. No se necesita otra dependencia Python por el
cambio de motor. Se fija FastStream a una minor conocida mientras permanezca antes de la
versión 1.0. FastStream queda confinado al adaptador de entrada y al composition root. El
dominio y los casos de uso no importan tipos,
decoradores ni excepciones del framework.

Esta frontera permite reemplazar FastStream por `aio-pika` sin modificar la lógica de aplicación
si su mantenimiento o compatibilidad dejan de ser adecuados.

FastStream dispone de `Depends` para subscribers, pero el composition root puede construir
las dependencias y entregarlas al consumer. El mecanismo de inyección elegido no debe aparecer
en los puertos ni en sus implementaciones de aplicación.

FastStream no implementa por sí mismo la política de reintentos del negocio. La topología del
broker y el caso de uso definen reintentos, clasificación de errores e
idempotencia. Compartir AMQP no implica que LavinMQ implemente todas las extensiones de
RabbitMQ; ver [ADR 0004](adr/0004-lavinmq-cloudamqp.md).

### Cloud Run Service

El destino de despliegue es un Cloud Run Service con HTTP y un consumidor AMQP continuo en
el mismo proceso. Usa facturación por instancia, mínimo de una instancia y un máximo inicial
acotado. Uvicorn escucha en `0.0.0.0:$PORT` y FastStream conserva su ciclo de vida de arranque
y cierre ordenado. La transición desde el Worker Pool sigue el
[procedimiento de despliegue](cloud-run-service.md). [ADR 0007](adr/0007-cloud-run-service.md)

## Topología AMQP

Topología declarada por el código actual para el correo de recuperación. El uso de `quorum`
y dead-lettering `at-least-once` corresponde a RabbitMQ, se conserva por compatibilidad futura
y **no está validado como garantía en LavinMQ**:

```text
exchange: notifications.commands             durable, topic
  routing key: email.send.v1
       │
       ▼
queue: notifications.email.send.v1           durable; argumento quorum heredado
       │
       ├─ error transitorio ─▶ retry.60s  ─┐
       ├─ error transitorio ─▶ retry.120s ├─ TTL + DLX ─▶ cola principal
       ├─ error transitorio ─▶ retry.240s ─┘
       │
       └─ inválido/permanente/agotado ─▶ descarte (FAILED persistido si válido)
```

Las colas de retry con TTL y dead-letter exchange evitan depender de un exchange demorado.
LavinMQ también ofrece mensajes demorados, pero no se usan en la topología actual.
Las colas internas usan el exchange por defecto para su publicación y vuelven a
`notifications.commands` al vencer su TTL. La configuración exacta y los estados están en
[message-delivery.md](message-delivery.md).
No se declara DLQ ni exchange de fallos terminales. El exchange `notifications.commands` actúa
como DLX únicamente para el retorno de los retries.

Requisitos de transporte:

- Conexión AMQPS con validación TLS.
- Credenciales con permisos mínimos sobre el virtual host del servicio.
- Exchanges y colas durables, mensajes persistentes y publisher confirms.
- Publicación `mandatory` cuando el emisor necesite detectar mensajes no enrutables.
- Acknowledgements manuales después de completar el procesamiento.
- `prefetch` y concurrencia acotados por la capacidad y cuota del proveedor de correo.
- Heartbeats, reconexión y cierre ordenado.
- Tamaño máximo de mensaje definido; los adjuntos no viajan por el broker.

Los publisher confirms y acknowledgements manuales permiten detectar publicaciones fallidas y
recuperar trabajo no confirmado, pero los mensajes pueden repetirse y el consumidor debe ser
idempotente. No se promete que el retorno por TTL/DLX tenga la garantía específica de
dead-lettering `at-least-once` de RabbitMQ quorum.

## Procesamiento, reintentos e idempotencia

El adaptador valida el payload y lo traduce a un comando de aplicación. PostgreSQL reclama
atómicamente el `message_id` y asigna un intento. Un lease de 60 segundos impide envíos
simultáneos; cada actualización comprueba el número de intento. Para errores transitorios, el
consumidor publica una copia persistente en una cola de retry y espera la confirmación del
broker antes de confirmar el original. Ante fallos terminales válidos, guarda `FAILED` y
confirma sin republicar; los contratos inválidos se confirman sin crear inbox. Las fallas
inesperadas de infraestructura usan `nack(requeue=True)` de resguardo. Sin DLX en la cola
principal, LavinMQ descarta los mensajes que agoten `x-delivery-limit: 5`.

La política específica de recuperación permite cuatro intentos: inmediato, después de 1, 2 y
4 minutos. No se inicia un envío cuando falta menos de un minuto para `expires_at`. Si el token
vence 10 minutos después de emitirse, la ventana de envío termina a los 9 minutos.

SMTP no permite garantizar exactamente una vez. Si el proceso muere después de que SMTP acepta
el correo pero antes de persistir `SENT`, puede existir un duplicado. Se preferirá un proveedor
transaccional con clave de idempotencia; si se elige SMTP, este riesgo debe aceptarse y medirse.

## Persistencia

PostgreSQL es propiedad de este microservicio y conserva únicamente su estado. No accede a
tablas de otros servicios.

Modelo conceptual inicial:

```text
email_deliveries
- delivery_id             PK
- message_id              UNIQUE
- correlation_id
- recipient
- template_id
- template_version
- status
- attempts
- provider_message_id     nullable
- last_error_code         nullable
- expires_at              nullable
- lease_until             nullable
- retry_after             nullable
- created_at
- updated_at
- sent_at                 nullable
```

Los campos con datos personales tendrán retención limitada. No se almacenarán credenciales,
cuerpos renderizados completos ni secretos. Los cambios del esquema se gestionarán con
migraciones.

En el contrato vigente, `correlation_id` del payload contiene el username normalizado. El
adaptador lo traduce a `username` en la aplicación, pero la columna SQL histórica conserva el
nombre `correlation_id`. Es un dato personal y no sirve para distinguir solicitudes distintas del
mismo usuario. `message_id` identifica cada comando para la idempotencia. La propiedad AMQP
`correlation_id` puede transportar un identificador de traza independiente y se conserva al
reenviar mensajes. La persistencia se implementa con SQLAlchemy 2 async y `asyncpg`.

## Proveedor de correo

La aplicación depende del puerto asíncrono `EmailSender`:

- Una cuenta con SMTP se implementará con un cliente async como `aiosmtplib`.
- Un proveedor con API transaccional se implementará con un cliente HTTP asíncrono.
- Las credenciales y el remitente se inyectarán desde configuración.
- SPF, DKIM y DMARC se configuran en el dominio del proyecto.
- Yimeouts, rate limits y códigos del proveedor se traducen a errores de aplicación estables.

La elección concreta del proveedor se documentará en un ADR cuando estén confirmadas la cuenta,
las cuotas y la capacidad de idempotencia.

## Health checks en Cloud Run

### Probes HTTP

- `GET /internal/livez` responde 204 mientras el proceso y el event loop progresan.
- `GET /internal/readyz` responde 204 si LavinMQ y PostgreSQL están disponibles y 503
  ante fallos o timeout. La comprobación completa tiene un presupuesto de dos segundos.

Cloud Run usa readiness para decidir si envía tráfico HTTP a la instancia. FastStream
gobierna el ciclo de vida del consumidor AMQP. El acceso externo a los probes se hace
con IAM directamente en el Service. [Configuración y verificación](cloud-run-service.md)

## Red y secretos en Google Cloud

- La URI AMQPS, credenciales de LavinMQ, credenciales del correo y contraseña de base se
  almacenan en Secret Manager y se exponen como variables o volúmenes secretos.
- La identidad de Cloud Run usa una service account dedicada con mínimo privilegio.
- Si CloudAMQP expone un endpoint público sin allowlist, Cloud Run puede conectarse
  directamente por AMQPS y no necesita VPC solo por este motivo.
- Si el proveedor aplica allowlist por IP, el egreso de Cloud Run debe pasar por Direct VPC
  egress o un conector VPC y por Cloud NAT con una IP estática. Esa IP es la única que se autoriza
  en el proveedor; no se deben permitir rangos públicos amplios.
- Si el proveedor ofrece conectividad privada compatible, se preferirá frente al endpoint
  público, siempre que no agregue una complejidad desproporcionada para el proyecto.
- La región de Cloud Run debe elegirse cercana a la región del broker externo, la base y el
  proveedor de correo para reducir latencia de acknowledgements, costo de egreso y timeouts.
- La aplicación debe validar el certificado y hostname del broker; no se desactiva TLS para
  resolver problemas de conectividad.
- Las conexiones y pools deben tener límites compatibles con la cantidad máxima de instancias.

## Observabilidad

Logs estructurados mínimos:

- `message_id`, `correlation_id`, `delivery_id` y `template_id`;
- transición de estado y número de intento;
- duración y resultado del proveedor;
- motivo normalizado de retry o fallo.

Nunca se registran credenciales, contenido completo del correo ni datos de plantilla sensibles.

Métricas iniciales:

- mensajes recibidos, enviados, reintentados, fallidos y expirados;
- duración del procesamiento y del proveedor;
- entregas en curso;
- errores por categoría;
- conexión y reconexiones a LavinMQ;
- profundidad y edad del mensaje más antiguo por cola, obtenidas desde LavinMQ/monitorización.

Alertas mínimas:

- tasa sostenida de `FAILED` o `EXPIRED`;
- antigüedad creciente de la cola principal;
- tasa sostenida de errores o retries;
- ausencia de consumidores;
- reinicios repetidos del Cloud Run Service.

## Dependencias

Vigentes:

- `uv` como gestor;
- `faststream[rabbit,cli]`, fijado dentro de una minor compatible;
- `pydantic-settings`;
- `structlog`;
- `uvicorn` para servir FastAPI y los probes ASGI de FastStream;
- `sqlalchemy`, `asyncpg`, `email-validator` y `aiosmtplib` para el inbox y el correo;
- `fastapi` para el registro HTTP con identidad aportada por Gateway; la
  autenticación y revocación del usuario pertenecen a GW, sin Redis ni JWT en NS;
- `pytest`, `pytest-asyncio`, `httpx`, Ruff y cobertura para pruebas.

Agregar solo si una necesidad concreta lo justifica:

- `alembic` cuando las migraciones SQL existentes requieran versionado automatizado;
- un cliente HTTP asíncrono si se reemplaza SMTP por una API transaccional.

FastStream usa `aio-pika` sobre AMQP 0-9-1. La persistencia de entregas y el
trabajo asíncrono usan PostgreSQL y LavinMQ. El
[plan de push sin Redis](plans/plan-push-sin-redis.md) detalla el corte para
retirar Redis de la validación HTTP y del estado compartido de push. El código
F6 consume el principal de GW por cabeceras y conserva autorización de recursos.
La revisión de permisos y el corte desplegado siguen pendientes; ver la
[auditoría del límite de acceso](gateway-access-audit.md).

## Estrategia de pruebas

1. Tests unitarios de políticas y servicios de aplicación, y de dominio si existe, sin broker,
   base ni proveedor.
2. Tests del adaptador con `TestRabbitBroker` de FastStream.
3. Tests de persistencia contra PostgreSQL real.
4. Tests de integración contra LavinMQ real para ack, redelivery, retries, descarte y reconexión.
5. Fake del proveedor de correo para timeouts, rate limiting, errores permanentes e idempotencia.
6. Prueba de shutdown durante un mensaje en curso y posterior redelivery.
7. Smoke test de la imagen desplegada en Cloud Run Service.

Los tests en memoria de FastStream no sustituyen los tests AMQP reales porque no reproducen la
persistencia, los confirms, la red ni toda la semántica de dead-lettering.

## Decisiones y verificaciones pendientes

1. Versión de LavinMQ en CloudAMQP, región, endpoint público o privado, requisitos de
   allowlist, tipo de plan y comportamiento efectivo de los argumentos heredados de RabbitMQ.
2. Proveedor de correo: SMTP o API transaccional, cuotas e idempotencia.
3. Dominio remitente, SPF/DKIM/DMARC y política de rebotes.
4. Contrato definitivo y servicio responsable de publicar `SendEmail v1`.
5. PostgreSQL administrado elegido y política de retención.
6. Objetivos operativos: volumen, latencia, número de intentos y retención del inbox.
