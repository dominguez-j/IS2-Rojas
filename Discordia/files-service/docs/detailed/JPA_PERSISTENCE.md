# Persistencia JPA de coordinación

Las tablas del [DER](DATABASE_SCHEMA.md) tienen
entidades en `adapter/out/persistence/entity` y repositorios Spring Data en
`adapter/out/persistence/repository`. Los adaptadores
específicos de obligación, recibos, tareas y outbox
implementan los puertos de aplicación. No se usa `JdbcTemplate` en producción.

## Mapeo y lectura del código

| Tabla | Entidad | Repositorio Spring Data |
|---|---|---|
| upload_control | UploadControlEntity | UploadControlJpaRepository |
| promotion | PromotionEntity | PromotionJpaRepository |
| deletion_request | DeletionRequestEntity | DeletionRequestJpaRepository |
| deletion_delivery | DeletionDeliveryEntity + DeletionDeliveryIdEntity | DeletionDeliveryJpaRepository |
| inbox | InboxEntity | InboxJpaRepository |
| outbox | OutboxEntity | OutboxJpaRepository |
| worker_task | WorkerTaskEntity | WorkerTaskJpaRepository |
| thumbnail_generation | ThumbnailGenerationEntity | ThumbnailGenerationJpaRepository |
| message_upload_reservation | MessageUploadReservationEntity | MessageUploadReservationJpaRepository |
| message_attachment_cleanup_dispatch | AttachmentCleanupDispatchEntity | AttachmentCleanupDispatchJpaRepository |
| message_attachment_cleanup_generation | AttachmentCleanupGenerationEntity + AttachmentCleanupGenerationId | AttachmentCleanupGenerationJpaRepository |
| message_attachment_cleanup_recovery | AttachmentCleanupRecoveryEntity | AttachmentCleanupRecoveryJpaRepository |
| linked_attachment_deletion | LinkedAttachmentDeletionEntity | LinkedAttachmentDeletionJpaRepository |
| worker_dispatch_recovery | WorkerDispatchRecoveryEntity | WorkerDispatchRecoveryJpaRepository |

ThumbnailRecoveryJpaRepository consulta la proyección de controles, recibos y
promociones para el barrido de tareas faltantes. No introduce otra tabla ni
dependencias entre adaptadores de repositorio; la aplicación coordina el reclamo,
el lock de cada upload y la admisión atómica de snapshot/tarea.

Las entidades son representaciones del almacenamiento, no reemplazan modelos de
dominio/aplicación. Los JSON se mapean como JSONB; las asociaciones FK son lazy,
de lectura y sin cascadas. Los adaptadores escriben los IDs de las relaciones
explícitamente, sin cargar grafos para admitir o reclamar una tarea.

Los casos de uso de aplicación declaran las transacciones y usan puertos específicos.
Los adaptadores mapean entidades y realizan sus lecturas y escrituras. `PersistenceStore`
es solo un helper de tests; no se registra en el runtime. Cada entidad trunca sus
fechas a microsegundos antes de escribir; el reloj durable sigue siendo PostgreSQL.
Spring asocia el EntityManager al hilo y a la transacción actuales.
ThumbnailGenerationEntity conserva un snapshot JSONB validado por ThumbnailJob.
El adaptador solo serializa y persiste; admisión, transiciones, cancelación y
publicación viven en los casos de uso de miniaturas. El control del upload se
toma antes de leer o modificar ese snapshot para una transición.
## Concurrencia conservada

- El control del upload se inserta con `ON CONFLICT DO NOTHING` y después se
  bloquea con `PESSIMISTIC_WRITE`. Una validación y una baja siguen tomando el
  mismo control, sin locks durante GCS o publicación.
- Los reclamos de tareas usan una consulta PostgreSQL de selección
  `SKIP LOCKED` más actualización y `RETURNING`. El recibo se construye con
  los valores devueltos por la sentencia, incluso si la tarea ya estaba cargada
  en el contexto JPA. La recuperación de bajas también usa `SKIP LOCKED`.
- Completar, renovar o fallar una tarea bloquea solo el reclamo con token y
  plazo vigentes. No basta cargar una entidad y guardarla por ID.
- Después de adquirir un lock, se refrescan entidades previamente cargadas
  cuando una espera podría haber dejado su estado obsoleto en la sesión.
- Calcular fechas antes de cambiar estados que tienen campos asociados. Hibernate
  puede hacer flush antes de una consulta: `markSent` y `complete` actualizan juntos
  estado y fecha, sin consultas intermedias que violen los CHECK existentes.
- Las consultas nativas preservan inserciones idempotentes, reservas y
  actualizaciones condicionales con reloj de PostgreSQL. Los reclamos de limpieza
  de adjuntos devuelven proyecciones de la sentencia. La baja vinculada lee
  su resultado desde la entidad JPA. El estado de una generación de limpieza
  se actualiza con su entidad bajo el lock de la obligación.

JPA no ofrece una transacción distribuida: GCS y el broker siguen fuera de los
límites transaccionales declarados mediante `TransactionManager`. Resultado/inbox/outbox/tarea permanecen en un mismo
commit. Tampoco reemplaza marcadores GCS ni convierte un token en cancelación de I/O.

## Consecuencias y verificación

Hibernate administra mapeo y escritura; el código normal deja de reconstruir
filas con SQL. Las pocas consultas nativas quedan en interfaces de repositorio
con Javadoc. Se conserva dependencia PostgreSQL donde protege la coordinación.

Flyway administra el esquema y Hibernate lo valida. Las pruebas de integración usan JPA real sobre
PostgreSQL descartable, con `ddl-auto=validate`; SQL en tests permite comprobar
la base independientemente del ORM y provocar fallos/reservas vencidas.

Las tablas son necesarias para el arranque JPA, incluso si los flujos están
deshabilitados. No habilitar migraciones o baseline sobre una base existente por
suposición. La configuración de consola desactiva el canal de errores JDBC de
Hibernate, que puede imprimir filas/payloads, y limita el canal de conexiones a
WARN; los fallos de flujos siguen registrándose con tipo/código sanitizados.
