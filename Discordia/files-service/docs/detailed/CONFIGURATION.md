# Configuración y despliegue

## Capacidades

`application.yml`: nombre `discordia-bucket-and-images-processor`, base local
`discordia_bis`, puerto `${PORT:80}`, JPA `ddl-auto=validate`, Flyway opt-in.
Sin credenciales fallback en la aplicación. Compose conserva credenciales locales
de desarrollo; nunca reutilizarlas en producción. Probes: proceso/PostgreSQL,
no disponibilidad de Google, LavinMQ o handlers.

| Variable | Uso / default |
|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Base FS propia; usuario/clave sin default en app |
| `DB_POOL_SIZE` | Conexiones por instancia, 10 |
| `FLYWAY_ENABLED` | `false`; aplica las migraciones propias únicamente cuando se habilita |
| `BIS_TASKS_ENABLED` | `false`; registra repositorio de tareas, no inicia dispatcher |
| `BIS_STORAGE_ENABLED` | `false`; crea cliente GCS HTTP con ADC |
| `BIS_PUBSUB_ENABLED` | `false`; registra factory de Subscriber, no inicia consumo |
| `GCS_PUBSUB_SUBSCRIPTION` | Nombre completo `projects/.../subscriptions/...`, obligatorio al habilitar |
| `BIS_PUBSUB_CONCURRENCY` | 8 hilos virtuales de recepción y mensajes pendientes por instancia |
| `BIS_VALIDATION_CONCURRENCY` | 8 validaciones simultáneas en platform threads por instancia |
| `BIS_VALIDATION_MAX_DIMENSION` | 8192; máximo inclusivo positivo de ancho y alto |
| `BIS_VALIDATION_MAX_PIXELS` | 10000000; máximo inclusivo positivo del producto ancho por alto |
| `BIS_VALIDATION_LEASE` | 2m de reserva durable; renovación entre fases, sin heartbeat periódico |
| `BIS_PUBSUB_MAX_OUTSTANDING_BYTES` | 40.000.000 bytes de mensajes, no imágenes |
| `BIS_PUBSUB_MAX_ACK_EXTENSION` | 30m; SDK renueva en extensiones de 30–60 segundos |
| `BIS_VALIDATION_ENABLED` | `false`; habilita admisión Pub/Sub |
| `BIS_VALIDATION_EVENT_DISPATCH` | `false`; con validación habilitada, activa las señales de LavinMQ y un respaldo de 12 h. Requiere V20 y LavinMQ 2.11 o compatible. |
| `GCS_PENDING_BUCKET`, `GCS_VALIDATED_BUCKET` | Obligatorios y distintos al habilitar validación |
| `BIS_OUTBOX_CONCURRENCY` | 2 publicaciones concurrentes por instancia |
| `BIS_OUTBOX_LEASE` | 2m; debe superar dos veces el timeout de confirmación |
| `BIS_OUTBOX_CONFIRM_TIMEOUT` | 10s; espera máxima por confirmación del broker |
| `BIS_OUTBOX_EVENT_DISPATCH` | `false`; con `true`, despierta por identidad tras commit y recupera cada 12 h |
| `BIS_DELETION_ENABLED` | false; activa el receptor de admisión de bajas |
| `BIS_AVATAR_DELETION_EVENT_DISPATCH` | false; con bajas habilitadas, ejecuta DELETE de avatar por LavinMQ y conserva el respaldo de 12 h. Requiere el esquema vigente y LavinMQ 2.11 o compatible. |
| `BIS_EMOJI_DELETION_EVENT_DISPATCH` | false; con bajas habilitadas, ejecuta DELETE de emoji por LavinMQ y conserva el respaldo de 12 h. Requiere V22 y LavinMQ 2.11 o compatible. |
| `BIS_SERVER_ICON_DELETION_EVENT_DISPATCH` | false; con bajas habilitadas, ejecuta DELETE de ícono de servidor por LavinMQ y conserva el respaldo de 12 h. Requiere V25 y LavinMQ 2.11 o compatible. |
| `BIS_RECONCILIATION_EVENT_DISPATCH` | false; con bajas habilitadas, ejecuta RECONCILE por LavinMQ y busca obligaciones sin tarea al arrancar y cada 12 h. Requiere V23 y LavinMQ 2.11 o compatible. |
| `BIS_DELETION_CONCURRENCY`, `BIS_DELETION_LEASE` | 2 workers I/O; reserva 2m |
| `BIS_DELETION_LISTENER_CONCURRENCY` | 1 receptor AMQP de admisión |

Los flags de despacho se configuran como variables de entorno de cada réplica.
Las migraciones crean el esquema y preparan el trabajo previo. Con el flag de un
flujo en `false`, quedan pausados su despacho y sus respaldos de ejecución. Si
la admisión sigue habilitada, el trabajo nuevo queda pendiente en PostgreSQL.
Habilitar los flags de los flujos que deban avanzar y el flag del outbox para
publicar sus resultados.

La factory utiliza un stream pull y ejecutor acotado; quien crea el Subscriber
lo inicia/detiene el lifecycle de validación con `BIS_VALIDATION_ENABLED=true`.
Habilitar además `BIS_TASKS_ENABLED=true`, `BIS_STORAGE_ENABLED=true` y
`BIS_PUBSUB_ENABLED=true`; configurar buckets, suscripción, base propia con las migraciones vigentes
y conexión LavinMQ mediante `spring.rabbitmq.*`. Rabbit tiene confirms
correlacionados, retornos y `mandatory`; FS declara `avatar.events` durable.
El consumidor externo declara su cola y binding antes de publicar. Un retorno
no se marca como envío. El receptor de bajas inicia solo con `BIS_DELETION_ENABLED=true`, ACK manual y
cola propia durable/DLQ. Para bajas sin validación no se requiere Pub/Sub.

Node para herramientas documentales: por instrucción del usuario, WSL con nvm y
`nvm use 22`. No usar el runtime Node de Windows para estas operaciones.

## Confirmación de adjuntos

| Variable | Uso |
|---|---|
| `BIS_MESSAGE_UPLOAD_CONFIRMATION_ENABLED` | `false`; inicia el consumidor pull de adjuntos |
| `BIS_MESSAGE_UPLOAD_SUBSCRIPTION` | `projects/.../subscriptions/...` dedicada y distinta de la suscripción de validación |
| `BIS_MESSAGE_UPLOAD_BUCKET` | `message-files`; mismo bucket privado usado para firmar las reservas, distinto de los buckets de imágenes |
| `BIS_TASKS_ENABLED` | `true` para acceder a las reservas y al outbox en PostgreSQL |
| `BIS_OUTBOX_EVENT_DISPATCH` | `true` para despachar los avisos después del commit y activar el respaldo de 12 horas |

Usar las migraciones vigentes de PostgreSQL. El consumidor comparte el
transporte y la capacidad de Pub/Sub. Para publicar, configurar la conexión
LavinMQ, autorizar la identidad de FS sobre el exchange directo durable
`message.attachment-upload.v1` y habilitar el binding de Messaging.
El [outbox](OUTBOX_POLLER.md) conserva los avisos mientras el despacho esté
deshabilitado. Ver [topología, permisos y ACK](GOOGLE_EVENTS.md#finalización-de-adjuntos-de-mensajes).

Con confirmación y despacho por eventos habilitados, FS también consume el
[replay de confirmaciones](../../contracts/MESSAGE_ATTACHMENT_UPLOAD_CONFIRMED.md#replay-de-la-confirmación).
Messaging publica en `message.attachment-upload-replay.v1`. FS declara y
consume su cola de solicitudes y publica los cierres en el exchange de
confirmación. Verificar los permisos de declaración y consumo de FS y el
binding de Messaging para ambos resultados antes de habilitar el replay.

## Descarga de adjuntos de mensajes

| Variable | Uso |
|---|---|
| `BIS_MESSAGE_DOWNLOAD_ENABLED` | `false` en FS y en Messaging. Habilita la emisión en FS y las consultas de vínculo de canal y autorización de DM en Messaging. |
| `BIS_MESSAGE_DOWNLOAD_GATEWAY_SUBJECT` | Subject Google de la identidad de Cloud Run del Gateway. Debe ser distinto del subject de Messaging. |
| `BIS_MESSAGE_DOWNLOAD_MESSAGING_ORIGIN`, `BIS_MESSAGE_DOWNLOAD_SERVERS_ORIGIN` | Orígenes HTTPS de las APIs internas. Para pruebas locales se admite HTTP de loopback. |
| `INTERNAL_SERVICE_SECRET` | Credencial interna que Messaging y Servers Service ya usan. Configurar en FS mediante `SecretVault`. |
| `BIS_DOWNLOAD_ROUTE_ENABLED`, `BIS_SERVICE_URI` | En el Gateway. Habilitan el proxy del namespace público `/api/v1/attachments` y apuntan al origen HTTPS de Cloud Run de FS. |

La cuenta firmante
necesita lectura de objetos del bucket privado. La identidad de ejecución del
Gateway requiere `roles/run.invoker` sobre FS. Conservar la audiencia de FS
configurada con el origen de Cloud Run y la identidad de Messaging autorizada
para reservar cargas y consultar su estado. Activar FS y Messaging antes de
abrir la ruta del Gateway.

Para retirar el campo de revocación, desplegar primero Messaging con el
borrado lógico como corte y después FS con Flyway deshabilitado. Aplicar V24
cuando hayan salido de servicio las revisiones de FS que todavía leen o
escriben la columna; esa migración impide volver a esas revisiones.
Ver [contrato del flujo](../../contracts/MESSAGE_ATTACHMENT_DOWNLOAD.md).

## Limpieza de adjuntos abandonados

`BIS_MESSAGE_ATTACHMENT_CLEANUP_ENABLED` vale `false` por defecto. En FS,
habilita admisión, publicación diferida, respaldo cada 12 horas, consumo y
borrado después de aplicar V13–V15. La identidad de FS necesita consultar,
crear, reemplazar y borrar objetos en el bucket de adjuntos. Mantener
los marcadores vivos fuera de las reglas de eliminación automática.
Mantener el bucket configurado para
las reservas pendientes de confirmación. En Messaging, la misma variable
controla el consumidor que decide el cierre. Antes de activarla, verificar el
flujo con GCS y LavinMQ en staging y confirmar los bindings y permisos de las
dos direcciones. Ver [contrato de cierre](../../contracts/MESSAGE_ATTACHMENT_CLEANUP.md).

Para el corte que instala marcadores, retirar primero los consumidores de
limpieza anteriores. Una vez fuera de servicio, activar los consumidores
nuevos y dejar que las señales pendientes se recuperen en LavinMQ o en el
barrido de FS.

`BIS_LINKED_ATTACHMENT_DELETION_ENABLED` vale `false` en ambos servicios. En
FS requiere que `BIS_MESSAGE_ATTACHMENT_CLEANUP_ENABLED` esté habilitada
para usar el mismo ejecutor, y la migración V16 aplicada. En Messaging habilita
el outbox de la migración 010 y el proceso semanal. El proceso necesita una
instancia de Messaging activa en segundo plano. Ver [contrato de baja](../../contracts/LINKED_ATTACHMENT_DELETION.md).

## Miniaturas


| Variable | Default o requisito |
|---|---|
| BIS_THUMBNAIL_ENABLED | false |
| BIS_THUMBNAIL_EVENT_DISPATCH | false; con miniaturas habilitadas, activa la generación por LavinMQ y un respaldo de 12 h. Requiere V21 y LavinMQ 2.11 o compatible. |
| BIS_THUMBNAIL_CONCURRENCY | 2 tareas por instancia |
| BIS_THUMBNAIL_LEASE | 5m, reloj PostgreSQL; una renovación antes de ImageKit |
| BIS_THUMBNAIL_POLL_INTERVAL | 1s; intervalo de comprobación de trabajo de recuperación de miniaturas faltantes |
| BIS_THUMBNAIL_HTTP_TIMEOUT | 30s |
| BIS_THUMBNAIL_SIGNED_URL_TTL | 10m; mayor que el lease |
| BIS_THUMBNAIL_ENDPOINT | Endpoint HTTPS del Web Proxy ImageKit, sin query ni fragmento |
| BIS_THUMBNAIL_SIGNER | Email de cuenta Google firmante con acceso al original |
| BIS_THUMBNAIL_MAX_DIMENSION | 256, de 1 a 256 |
| BIS_THUMBNAIL_QUALITY | 80, de 1 a 100 |
| BIS_THUMBNAIL_MAX_BYTES | 300000, de 1 a 300000 |
| IMAGEKIT_PRIVATE_KEY | SecretVault; exigida solo con generación habilitada |
| BIS_RECOVER_MISSING_THUMBNAIL_FEATURE_ENABLED | false; barrido de admisión, requiere TN habilitada |
| BIS_MISSING_THUMBNAIL_RECOVERY_INTERVAL | 15m; ventanas UTC, segundos enteros positivos |
| BIS_MISSING_THUMBNAIL_RECOVERY_BATCH_SIZE | 100; entre 1 y 1000 candidatos por página |

Los parámetros no sensibles provienen de ConfigVault y los valores acordados son
defaults. La receta se conserva al admitir para no alterar tareas con redespliegues.
La reserva debe superar cuatro veces el timeout HTTP para dejar margen operativo;
no constituye un SLA. La identidad de ejecución tiene Token Creator sobre la
cuenta firmante y esta tiene lectura del original, sin claves JSON exportadas.
No se guardan ni registran URLs firmadas. Cambios de configuración requieren redespliegue.

La generación de miniaturas es independiente y opt-in mediante
`BIS_THUMBNAIL_ENABLED`; requiere persistencia y GCS habilitados, buckets y broker
configurados. `IMAGEKIT_PRIVATE_KEY` solo se exige con ese flag encendido. Endpoint,
cuenta firmante, límites, concurrencia y tiempos provienen de ConfigVault; consultar
la [implementación de TN](THUMBNAILS_DESIGN.md).
Aplicar V7 solo después de revisar la migración de la base propia; amplía las
familias de baja persistidas y agrega la tabla de snapshots. No migra Neon automáticamente.
Con JPA validate se requiere V7 aun si el flag de TN está apagado. Coordinar la
migración y el reemplazo de workers: no mezclar con instancias que rechacen la
clave de miniatura en la familia de baja. Mantener generación apagada hasta
completar esquema, configuración y verificaciones manuales.

La recuperación requiere revisar/aplicar V8: agrega RECOVER_MISSING_THUMBNAILS a
los tipos de worker_task, sin nuevas tablas ni reescritura de resultados. Admite
una tarea por ventana UTC y crea las TN faltantes por páginas, con token/lease y
sin llamar ImageKit desde el barrido. Reutiliza BIS_THUMBNAIL_LEASE para el reclamo
y BIS_THUMBNAIL_POLL_INTERVAL para comprobar trabajo recuperable. Con el despacho de generación habilitado,
el consumidor ejecuta las tareas admitidas. Apagar solo el flag de recuperación mediante
redespliegue conserva las tareas y la ejecución normal de TN.

## URLs de avatar

| Variable | Uso |
|---|---|
| `BIS_AVATAR_URL_ENABLED` | `false`; habilita las tres rutas internas de avatar |
| `BIS_AVATAR_URL_AUDIENCE` | Audiencia esperada del ID token de User Service |
| `BIS_AVATAR_URL_CALLER_SUBJECT` | Sujeto de Google autorizado; debe ser distinto de los sujetos de adjuntos |
| `BIS_AVATAR_URL_SIGNER` | Cuenta de servicio de Google usada para firmar; requiere Token Creator y lectura/escritura en los buckets |

La activación exige `BIS_TASKS_ENABLED=true`, `BIS_STORAGE_ENABLED=true`,
`GCS_PENDING_BUCKET`, `GCS_VALIDATED_BUCKET` y una cuenta firmante
`*.iam.gserviceaccount.com`. La tabla `avatar_upload_reservation` se crea en V26.
Las rutas son `POST /internal/v1/avatar-uploads`, `/avatar-downloads` y
`/avatar-thumbnail-downloads`. Ver el [contrato](../../contracts/AVATAR_URLS.md).
La reserva dura cinco minutos y la firma de descarga tiene la misma vigencia
máxima. No se registran URLs, tokens ni cuerpos.

La identidad de ejecución necesita `iam.serviceAccounts.signBlob` o Token Creator
sobre la cuenta firmante. La cuenta firmante necesita crear en el bucket pendiente
y leer en el bucket validado. El servicio de perfiles no valida el bucket de
destino: FS es la autoridad de la familia y la generación.

## Migración y despliegue

La reserva de adjuntos se activa con `BIS_MESSAGE_UPLOAD_ENABLED=true`,
`BIS_TASKS_ENABLED=true`, `BIS_STORAGE_ENABLED=true` y la migración V10 aplicada.
`BIS_MESSAGE_UPLOAD_AUDIENCE` identifica el servicio FS y
`BIS_MESSAGE_UPLOAD_CALLER_SUBJECT` contiene el `sub` de la cuenta de ejecución
de MS. Esa cuenta necesita permiso de invocación en Cloud Run. El firmante de
`BIS_MESSAGE_UPLOAD_SIGNER` necesita permiso para crear en el bucket privado
`BIS_MESSAGE_UPLOAD_BUCKET` (por defecto `message-files`). La identidad de FS
necesita permiso `iam.serviceAccounts.signBlob` sobre el firmante. Configurar
CORS para los orígenes del cliente y probar los encabezados del contrato.

Base PostgreSQL propia en Neon; TLS con verificación de identidad (`sslmode=verify-full`)
y certificados externos cuando corresponda. No usar URL/tablas del servicio de perfiles.
`baseline-on-migrate=false` y `clean-disabled=true`. Para base nueva vacía: usuario
configura conexión y `FLYWAY_ENABLED=true`, arranca FS y comprueba las migraciones
V1–V24 y el esquema descrito en el [DER](DATABASE_SCHEMA.md).
Para base existente: revisar esquema/respaldo y plan de migración antes de habilitar;
no baselinar por suposición ni ejecutar `flyway clean`. No ejecutar migraciones sobre Neon sin autorización específica.

En Cloud Run usar ADC de la cuenta de servicio, sin descargar claves.
Ver [despliegue y rollback](CLOUD_RUN_DEPLOYMENT.md).
Permisos: consumo sobre suscripción y lectura/copia/borrado en buckets permitidos;
sin administrar buckets ni firmar URLs del servicio de perfiles. Desarrollo puede usar ADC local
fuera del repo; configurar `GOOGLE_APPLICATION_CREDENTIALS` lo realiza el usuario.

GCS HTTP usa `StorageOptions.http()`; Pub/Sub usa gRPC con OkHttp auditado. No
reintroducir `grpc-netty-shaded`. Nombres/IAM externos no fueron verificados aquí.
LavinMQ: configurar propiedades `spring.rabbitmq.*` con credenciales propias,
TLS validado y ACL; no agregar credenciales al POM ni documentos. La topología
acordada está en [contracts](../../contracts/README.md); FS declara el exchange
de resultados y su cola de bajas/DLQ; no declara colas externas.

Ver [validación](OPERATION_COORDINATION.md#alta-y-validación-de-imágenes). Reservas y concurrencia
de outbox configurables; tiempo PostgreSQL, no relojes coordinados.
Limitar memoria y decodificación aparte de mensajes pendientes; no usar cantidad
de virtual threads como capacidad. No registrar binarios, secretos ni URLs firmadas.

## Política de acceso a variables de entorno

Los agentes no tienen permitido leer `.env` ni ningún `.env.*`, salvo
`.env.example`. No pedir permiso para esa lectura ni pedir al usuario que pegue
valores. Evitar también lecturas indirectas mediante búsquedas, historial/diffs,
logs, scripts o impresión del entorno. El ejemplo debe usar placeholders sin
credenciales reales.

Cuando una operación necesite configuración sensible, el agente indica nombres,
requisitos y comandos sin valores; el usuario configura las variables y ejecuta
la operación en su entorno. Por ejemplo, para la auditoría NVD:

1. El usuario configura `NVD_API_KEY` en su sesión o gestor de secretos, sin compartirla.
2. El usuario configura las credenciales externas de OSS Index si hacen falta.
3. El usuario ejecuta el Wrapper con `-Psecurity-audit verify` en su entorno.
4. Comparte únicamente estado de éxito/fallo y diagnóstico previamente revisado
   para retirar valores sensibles; no imprime ni comparte su archivo de entorno.

No pedir permiso para acceder al secreto como solución a un fallo de configuración.
Si el agente recibe un valor, debe descartarlo inmediatamente al terminar su labor:
no reutilizarlo ni copiarlo a código, logs, documentación, resúmenes, memoria o
mensajes a otros agentes. Conservar solo nombres de variables y resultados sanitizados.

## Logging

JSON ECS en stdout por defecto. `BIS_ENVIRONMENT` identifica el entorno (default local);
la versión del servicio se toma del POM. No hay exporter OpenTelemetry configurado.
Formato y límites: [logging](LOGGING.md).
