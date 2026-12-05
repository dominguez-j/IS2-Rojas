# Convenciones técnicas de observabilidad

## Implementación elegida

SLF4J con Logback y salida ECS JSON incorporada en Spring Boot, una línea por
registro en `stdout`. Sin dependencias nuevas, archivos locales, agente de
colección propio ni proveedor adicional. `severity` en la raíz permite clasificar
registros en Cloud Logging; `WARN` se traduce a `WARNING` y `TRACE` a `DEBUG`.
Se conserva también el nivel original en `log.level`.

Configuración: `logging.structured.format.console=ecs` y
`CloudLoggingJsonCustomizer`. El nombre proviene de `spring.application.name`;
la versión del servicio proviene del POM al construir, no del changelog documental.
`BIS_ENVIRONMENT` identifica el despliegue y vale `local` por defecto.
FS no configura instrumentación ni exportación OpenTelemetry. La presencia
de APIs/SDK transitivos de Google no acredita un sistema de trazas operativo.

[Spring Boot](https://docs.spring.io/spring-boot/4.0/reference/features/logging.html)
documenta ECS y sus customizers.
[Cloud Run](https://docs.cloud.google.com/run/docs/logging) recoge la consola y
reconoce campos de logging estructurado.

## Formato

Campos comunes del encoder: `@timestamp`, `message`, `severity`, `log.level`,
`log.logger`, `service.name`, `service.version` y `service.environment`.
ECS agrupa las claves con puntos bajo objetos (`event`, `error`, `log`, `service`);
los IDs sin puntos permanecen en la raíz. No depender del orden de las claves JSON.

| Campo de aplicación | Cuándo |
|---|---|
| `event.action` | Operación estable, por ejemplo `image.validation.completed` |
| `labels.workflow` | Flujo que emite el aviso de polling o recuperación. Disponible aunque falle el reclamo antes de obtener un ID. |
| `labels.task_age_ms`, `labels.eligible_age_ms` | Antigüedad desde el registro y desde la elegibilidad en `task.recovery.dispatched`, calculadas con el reloj de PostgreSQL. |
| `event.outcome` | `APPROVED`, `REJECTED`, `success`, `retry` o `technical_failure` |
| `event.reason` | Código del resultado; nunca texto recibido del cliente |
| `upload_id`, `event_id`, `task_id` | Identidades disponibles y necesarias para correlacionar |
| `error.type`, `error.code` | Fallas técnicas; tipo y código seguros, sin mensajes del proveedor |
| `storage_operation`, `provider_status_code` | Operación y código numérico devuelto por el SDK de GCS. En `image.deletion.failed` se incluyen ante una falla del proveedor, junto a `task_id`. |
| `error.description`, `provider_reason`, `provider_retryable` | Explicación fija y sanitizada de GCS, motivo reconocido por lista permitida e indicación de reintentabilidad del SDK. No se copia su mensaje externo. |
| `storage_bucket_format`, `storage_bucket_length`, `storage_object_kind` | En bajas GCS, forma y longitud del bucket persistido y clase de objeto (`PENDING`, `AVATAR`, `THUMBNAIL`), sin imprimir bucket ni clave. `BARE_NAME` describe la forma, no acredita que el nombre sea válido para Google. |
| `deletion_id`, `retry_scheduled` | La baja GCS identifica obligación y upload, además de tarea; informa si se registró reintento o se agotaron los cinco intentos. |
| `error.cause.type`, `error.cause.chain` | Tipos de causas sin mensajes, hasta diez niveles y con protección frente a ciclos. `error.description` usa explicaciones fijas de causas conocidas; una causa desconocida conserva sus tipos para investigar. |
| `error.origin` | Primer frame de aplicación encontrado por causa, priorizando la más profunda dentro del límite: clase, método y línea, sin rutas ni mensajes. Solo inspecciona los primeros cincuenta frames de cada causa y conserva el origen exterior si la causa interna no tiene frames FS. No imprime el stack completo. |
| `database_sql_state`, `database_failure` | SQLSTATE de cinco caracteres y clasificación de conflicto, deadlock, conexión, esquema o permisos. Nunca se imprimen consultas, filas ni URL de base. |
| `broker_failure` | `BROKER_NACK`, `UNROUTABLE`, `CONFIRMATION_TIMEOUT`, `CONFIRMATION_FAILED`, `INTERRUPTED` o `UNCONFIRMED`; distingue recepción negativa, falta de bindings y confirmación incierta. |
| `thumbnail_provider_failure`, `operation_stage` | ImageKit conserva clase de error y estado HTTP, sin URL ni cuerpo. La miniatura identifica preparación, recuperación, transformación, autorización, escritura o consolidación. Polling distingue reserva de capacidad, reclamo y despacho. |
| `provider_rpc_code` | Código enumerado del SDK Google/gRPC, sin copiar descripción, metadata ni credenciales. |

Ejemplo reducido; el encoder agrega servicio y datos del proceso:

```json
{"@timestamp":"2026-10-08T12:00:00Z","severity":"INFO","message":"Image validation completed","event":{"action":"image.validation.completed","outcome":"REJECTED","reason":"INVALID_IMAGE_FORMAT"},"upload_id":"123e4567-e89b-12d3-a456-426614174000"}
```

Los tiempos persistidos o usados como identidad siguen UTC y microsegundos de
PostgreSQL. El timestamp diagnóstico del encoder no se usa para ordenar trabajos,
calcular reservas ni reconstruir tiempos de base.

## Cuándo registrar

- `INFO`: cambios importantes confirmados; un rechazo de contenido también es INFO.
  Registrar una validación al crear su resultado, no al recibir cada duplicado.
- `WARN`: un intento técnico falla, no se registra el resultado o falla un reclamo.
  Registrar una vez en el responsable de la operación; no repetir la misma causa
  en cada capa. Consultar dentro del backoff no merece otro log de error.
- `ERROR`: agotamiento conocido, inconsistencia que impide continuar o capacidad
  indispensable perdida. No inferir agotamiento solo porque un token venció.
  Los commands devuelven si el fallo se registró y si agotó el ciclo; el quinto
  fallo registrado se emite como ERROR. Un fallo con token obsoleto no genera
  un falso registro de agotamiento. En outbox, `PUBLICATION_ATTEMPTS_EXHAUSTED`
  indica que cerró el ciclo inmediato y que queda una publicación pendiente.
- `DEBUG`: decisiones de diagnóstico, como omitir un duplicado o una reserva obsoleta.
- `TRACE`: detalle temporal de investigación, acotado y sin datos sensibles.

SLF4J no tiene FATAL: un fallo que impide arrancar usa ERROR y termina el arranque.
No agregar logs al dominio ni a cada getter, mapper o sondeo vacío.

Los usecases solicitan logs a `WorkflowLog`; el adaptador SLF4J difiere los de
éxito hasta `afterCommit`. Un rollback los descarta. El log no participa en la
transacción ni garantiza auditoría: una caída después del commit puede impedirlo.
La fuente durable es PostgreSQL. Se verifican commit y rollback en pruebas.

Usar la [API fluida de SLF4J](https://www.slf4j.org/manual.html) y `addKeyValue`;
para mensajes parametrizados, placeholders. Evitar concatenación y construir
texto costoso solo cuando el nivel esté habilitado. Preferir campos explícitos
a MDC en callbacks/executores; si se usa MDC, abrir un alcance y restaurarlo en
`finally`, propagándolo explícitamente a otros threads.

## Logs, trazas y spans

Un log registra un hecho. Una traza relaciona operaciones distribuidas; cada
span describe una operación con inicio, fin, duración, padre y resultado.
El stack trace de una excepción Java es otra cosa: no es un span ni una traza
distribuida. No inventar `trace.id`/`span.id` a partir de un UUID de tarea.

Hoy correlacionar por IDs de aplicación y consultar estado durable. Al incorporar
instrumentación, definir propagación y muestreo antes de emitir spans: un span
de procesamiento por entrega, hijos para base/GCS/broker y enlaces entre consumo
y publicación diferida. Una reentrega es otra ejecución del mismo trabajo.
La instalación del SDK/exporter y la propagación de contexto no están implementadas.

## Diagnóstico de una carga

Los diagnósticos de recepción se emiten en INFO sin habilitar DEBUG de SDKs. Correlacionar
la entrega con `pubsub_message_id` y la imagen con `upload_id`; los IDs Pub/Sub malformados
se sustituyen por `INVALID_MESSAGE_ID`. No imprimir atributos, contenido ni valores del entorno.

| Acción (`event.action`) | Qué confirma |
|---|---|
| `pubsub.subscriber.started` | El Subscriber arrancó con el receptor conectado; no prueba entrega ni acceso a GCS |
| `pubsub.subscriber.failed` / `pubsub.subscriber.start_failed` | Pérdida de recepción o fallo de arranque, en ERROR; solo tipo de excepción |
| `pubsub.message.received` | Entró una entrega al receptor; incluye ID y cantidad de bytes, sin cuerpo |
| `pubsub.message.ignored` | Se excluye antes de persistir: `UNSUPPORTED_EVENT_TYPE` o `UNEXPECTED_BUCKET` |
| `pubsub.message.invalid` | El mensaje inválido/conflictivo quedó registrado en base antes del ACK, en WARN |
| `image.validation.started` | La preparación permitió procesar; comienza la lectura GCS y luego la inspección |
| `image.promotion.started` | Existe una promoción durable y comienza la copia al bucket validado |
| `image.promotion.recorded` | La copia se verificó y se registró su generación; no implica aprobación final |
| `gcs.operation.failed` | GCS falló: `storage_operation=READ` o `COPY`, `provider_status_code` numérico; sin mensaje del proveedor |
| `image.deletion.failed` | Falla de baja correlacionada por `task_id`. Para GCS, `storage_operation` distingue `READ_BEFORE_FENCE`, `WRITE_FENCE`, `VERIFY_FENCE`, `LIST_VERSIONS` y `DELETE_VERSION`. El código cero indica que el SDK no informó un estado HTTP. |
| `image.validation.completed` | Resultado, cierre de tarea, inbox y outbox confirmados en base; `APPROVED` o `REJECTED` |
| `pubsub.message.ack_requested` / `pubsub.message.nack_requested` | Se solicitó ACK/NACK de admisión al SDK; no prueba recepción por Google ni procesamiento de la imagen |

`image.validation.failed` y `validation.receive` conservan los errores técnicos y de
registro. Un duplicado, una cancelación o un ciclo agotado pueden terminar sin otra
inspección. Los eventos ignorados no crean inbox; los inválidos sí. Un rechazo no copia.
La publicación del resultado sigue aparte mediante outbox.

En Logs Explorer, con el worker y período correctos, buscar todos los pasos de transporte:

```text
jsonPayload.event.action=~"^pubsub[.]"
```

Para una imagen, filtrar `jsonPayload.upload_id="<UUID>"`. Un fallo 403 identifica
una operación denegada, pero requiere revisar IAM/ACL; no se imprime la respuesta externa.
Después de desplegar diagnósticos, probar una carga nueva con otro `upload_id`:
un mensaje ya confirmado no se vuelve a entregar por agregar logs.

## Protección de datos

No registrar bytes de imagen, JSON recibido, payload outbox, URLs, metadatos del
cliente, perfiles, credenciales, headers de autenticación ni variables sensibles.
No usar `toString()` de requests/modelos completos como mensaje. Las excepciones
propias tienen mensajes constantes; preservar causas para diagnóstico no autoriza
imprimirlas. Los fallos externos se registran por tipo/código seguro, sin throwable.

El adaptador JPA desactiva `org.hibernate.orm.jdbc.error` en la consola: sus
mensajes pueden incluir valores de filas rechazadas por PostgreSQL. El canal
`org.hibernate.orm.connections.pooling` queda en WARN para no imprimir URLs al
arrancar. Los logs sanitizados del flujo y los registros durables siguen siendo
la referencia para fallos; no habilitar esos canales sin revisar sus datos.

Un stack trace solo se agrega tras revisar que su cadena de causas no contiene
secretos; el encoder limita longitud a 4096 caracteres y profundidad a 20 frames.
Esa truncación reduce volumen, no sanitiza información. No habilitar DEBUG de SDKs
o SQL indiscriminadamente en producción. Revisar permisos y retención de logs
en el entorno de despliegue, sin asumir recursos configurados por este repositorio.
