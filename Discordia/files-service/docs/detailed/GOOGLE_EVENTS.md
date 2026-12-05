# Recepción de eventos Google

La decisión tomada es recibir eventos directamente de la infraestructura Google.
LavinMQ transporta mensajes internos entre servicios y no es un paso obligatorio
para notificaciones GCS. FS se ejecuta como servicio stateless de Cloud Run.
La recepción elegida es GCS/Pub/Sub pull. Las garantías se explican en
[coordinación de operaciones](OPERATION_COORDINATION.md).

Verificar el arranque del suscriptor y la entrega real mediante la
[verificación de backlog](CLOUD_RUN_DEPLOYMENT.md#verificar-procesamiento-y-backlog).

Según el usuario, la suscripción tiene backoff exponencial con espera mínima de
10 segundos. Ese backoff controla reentregas cuando no se confirma la entrada.
El ACK confirma admisión durable de inbox y tarea. Las fallas de procesamiento
se reintentan desde PostgreSQL, con cinco intentos técnicos y backoff propios;
el publicador outbox tiene su presupuesto separado. El backoff de Pub/Sub solo
cubre fallas de admisión y pérdida de ACK, no la ejecución de imágenes.

## Consumo en Cloud Run

Flujo elegido: bucket pendiente → notificación `OBJECT_FINALIZE` → topic
Pub/Sub → suscripción pull → FS. El consumidor puede usar StreamingPull para
recibir continuamente y controlar concurrencia; no requiere un receptor adicional.
LavinMQ sigue transportando los resultados y comandos internos.

El consumidor pull sigue activo sin tráfico HTTP con una instancia mínima y
facturación basada en instancias. La publicación de mensajes no activa por sí
sola el escalado. La capacidad se ajusta con mediciones.

El cliente Pub/Sub está incorporado con transporte gRPC OkHttp y límites
configurables. Auditar transitivas y transporte al actualizarlo. GCS continúa sobre HTTP/JSON; esa elección no determina el
transporte del consumidor Pub/Sub ni permite reintroducir dependencias vulnerables.

## Esquemas externos

Las notificaciones GCS/Pub/Sub identifican finalización con `OBJECT_FINALIZE` y
atributos como `bucketId`, `objectId` y `objectGeneration`.

La notificación de finalización también puede originarse al copiar un objeto.
Filtrar el bucket pendiente evita que una copia al validado se procese como carga
nueva. Validar emisor, tipo, bucket permitido, nombre y generación del objeto.

## Reglas de recepción

Tolerar duplicados y desorden. Deduplicar por bucket/objeto/generación, además de
conservar los identificadores del proveedor que correspondan. Un ID de mensaje
por sí solo no identifica de forma suficiente una versión del archivo.

Confirmar después del commit conjunto de inbox y tarea VALIDATE_IMAGE, sin
esperar inspección, GCS ni LavinMQ. El SDK renueva el plazo mientras admite.
Un duplicado recibe ACK sin crear otra tarea, aun si el procesamiento sigue en curso.
Tras admisión, PostgreSQL recupera el trabajo mediante lease y token; una caída
antes del ACK puede reentregarse y el inbox permite deduplicar.

La validación incluye receptor y lifecycle opt-in con `BIS_VALIDATION_ENABLED`.
La fachada de validación y sus operaciones aplican estas reglas; conexión/IAM y entrega real no están verificados.
Ver [arquitectura](../../ARCHITECTURE.md) y [contrato](../../contracts/GCS_UPLOAD.md).

El contador de FS mide fallas de procesamiento, no entregas de Pub/Sub. Una
reentrega durante backoff recibe ACK tras comprobar su admisión, sin reiniciar el ciclo.
Al habilitar, revisar si existe DLQ: limitar a cinco entregas puede retirar un
mensaje antes de cinco fallas reales. El límite de entregas Google es aproximado;
no usarlo como sustituto del contador durable. Ver
[dead-letter topics](https://docs.cloud.google.com/pubsub/docs/dead-letter-topics).

## Finalización de adjuntos de mensajes

Configurar en el bucket privado de adjuntos una notificación `OBJECT_FINALIZE`
con `JSON_API_V1`, hacia un topic y una suscripción pull dedicados. Dar al agente
de servicio de Cloud Storage permiso `roles/pubsub.publisher` sobre el topic y
a la identidad de ejecución de FS `roles/pubsub.subscriber` sobre la
suscripción. Limitar quién escribe en el bucket y quién publica en el topic.
FS usa los metadatos de la notificación y la reserva en PostgreSQL para
confirmar la generación sin leer los bytes del archivo.

La suscripción se habilita con la [configuración de adjuntos](CONFIGURATION.md#confirmación-de-adjuntos).
La fila de reserva conserva la primera generación y permite deduplicar entregas
concurrentes. La primera confirmación registra en el mismo commit la generación,
el aviso para Messaging y su tarea de publicación. El ACK de Pub/Sub sigue a
ese commit. Un fallo
técnico provoca NACK para reentrega por Pub/Sub. Ver [contrato de
finalización](../../contracts/MESSAGE_UPLOAD_FINALIZATION.md) y
[notificaciones de Cloud Storage](https://cloud.google.com/storage/docs/pubsub-notifications).

## Habilitación del servicio por el usuario

Pub/Sub es un servicio administrado por uso, sin contratar un broker aparte.
Puede usarse con la prueba gratuita de Google Cloud mientras el crédito esté
vigente y el proyecto esté vinculado a esa cuenta de facturación. Consultar saldo,
vencimiento y tarifas en la consola; el crédito no es una suscripción permanente.

1. Seleccionar el proyecto vinculado a la cuenta de facturación con crédito.
2. Habilitar la API `pubsub.googleapis.com` en APIs y servicios.
3. Crear un topic normal y una suscripción de tipo Pull para FS.
4. Dar a la cuenta de servicio de Cloud Storage el rol Pub/Sub Publisher sobre
   ese topic y configurar en el bucket pendiente notificaciones `OBJECT_FINALIZE`.
5. Dar a la cuenta de servicio de FS Pub/Sub Subscriber sobre la suscripción,
   además de los permisos GCS específicos del flujo. Usar la identidad de Cloud Run,
   sin descargar claves para producción.

La notificación contiene metadatos/referencias, no los bytes de la imagen. No crear
un topic de importación de archivos ni una suscripción que exporte a Cloud Storage.
Los costos dependen de publicación, entrega, retención y transferencias en Pub/Sub,
además de Cloud Run y GCS. Consultar las tarifas oficiales al estimarlos;
la documentación del repositorio no fija precios ni cuotas gratuitas.

El POM incorpora `com.google.cloud:google-cloud-pubsub` y `grpc-okhttp`, alineados
con el BOM Google; conserva la exclusión de `grpc-netty-shaded`. No requiere Spring Cloud GCP ni un starter Spring adicional.

Fuentes oficiales:
[prueba gratuita](https://docs.cloud.google.com/free/docs/free-cloud-features),
[precios Pub/Sub](https://cloud.google.com/pubsub/pricing),
[configurar notificaciones GCS](https://docs.cloud.google.com/storage/docs/reporting-changes),
[cliente Java Pub/Sub](https://docs.cloud.google.com/pubsub/docs/reference/libraries),
[worker pools](https://docs.cloud.google.com/run/docs/overview/what-is-cloud-run#cloud-run-worker-pools),
[ejemplo de Pub/Sub pull en worker pool](https://codelabs.developers.google.com/codelabs/cloud-run/cloud-run-worker-pool-pull-based-subscriptions),
[notificaciones GCS](https://docs.cloud.google.com/storage/docs/pubsub-notifications),
[Eventarc y Cloud Run](https://docs.cloud.google.com/run/docs/triggering/storage-triggers),
[Pub/Sub push](https://docs.cloud.google.com/pubsub/docs/push).
