# Tablas de FS

Esquema vigente de las migraciones V1–V26. `PK`: primaria; `FK`: referencia SQL;
`UK`: única. `TIMESTAMPTZ` guarda microsegundos UTC. Los campos indicados como
opcionales admiten `NULL`; los demás son obligatorios.

Mapeo del código: [entidades y repositorios JPA](JPA_PERSISTENCE.md).

## Qué representa cada tabla

- `upload_control`: la ficha compartida de una carga, identificada por `upload_id`.
  Guarda el archivo de origen cuando se conoce y si se solicitó su eliminación.
  Validación y baja consultan esa misma ficha para impedir nuevas promociones y
  aprobaciones después de cancelar la carga. No es el resultado de validación.
- `promotion`: el registro de cada intento autorizado de copiar una imagen al
  bucket de validadas. Se crea antes de copiar y permite recordar si la copia
  quedó confirmada, incierta o ya se limpió. Una carga puede tener varios intentos;
  una fila no significa necesariamente que exista una copia distinta.
- `deletion_request`: la obligación de eliminar archivos de una carga, identificada
  por `deletion_id`. Conserva qué carga se pidió borrar, desde cuándo puede hacerse y si
  la baja sigue activa, agotó sus intentos o terminó. Las nuevas solicitudes de
  ejecución de esa misma baja actualizan su número, no crean otra obligación.
- `deletion_delivery`: el registro de cada solicitud numerada de ejecución de una
  baja recibida por FS. Vincula `deletion_id` y `request_no` con el mensaje recibido
  para distinguir reentregas de solicitudes nuevas. No registra el envío de la
  confirmación al servicio de perfiles ni cada intento técnico de borrado.
- `inbox`: el registro del procesamiento de entradas recibidas. Permite reconocer
  duplicados y conservar su estado; en validación también guarda el resultado y
  los fallos técnicos. En bajas, recibir y admitir el mensaje no significa haber
  terminado de borrar.
- `outbox`: los mensajes de resultado que FS guarda para publicar en el broker,
  junto con su estado de envío. Permite reintentar sin perder el mensaje ni cambiar
  su identidad. Un envío confirmado no significa que el servicio de perfiles ya
  lo haya procesado.
  V18 devuelve a `PENDING` publicaciones agotadas con una tarea recuperable
  y conserva el identificador consultado por sus consumidores.
- `worker_task`: los trabajos que FS debe ejecutar o reintentar: validar una imagen,
  generar su miniatura, borrar, reconciliar una baja o publicar un mensaje del outbox. Guarda cuándo
  ejecutarlos, presupuesto de fallos y owner/token/lease de su reclamo.
  `dispatch_confirmed_at` registra la última aceptación de una señal interna.
  La vista `avatar_deletion_dispatch` mantiene la clasificación que usan las
  revisiones anteriores durante el corte.
  La vista `broker_work_dispatch` expone bajas de avatares, emojis e íconos de servidor
  (V25), validaciones,
  miniaturas y reconciliaciones para calcular demoras y recuperar señales.
- `worker_dispatch_recovery`: guarda la próxima ventana de respaldo por tipo de
  tarea compartida entre réplicas. Los grupos son `PUBLISH_OUTBOX`, `AVATAR_DELETE`,
  `EMOJI_DELETE`, `SERVER_ICON_DELETE`, `VALIDATE_IMAGE`, `GENERATE_THUMBNAIL`, `RECONCILE` y
  `MISSING_RECONCILIATION`. Este último busca obligaciones sin tarea.
- `thumbnail_generation`: una fila por upload_id aprobado, con FK a upload_control.
  Su payload JSONB conserva ThumbnailJob: fuentes exactas, receta, animación,
  intención WRITING, estado terminal, salida, motivo y event_id estable. No duplica
  reserva ni contador; pertenecen a worker_task. La clave de salida es determinista.
- `avatar_upload_reservation`: conserva cada reserva HTTP de carga de avatar,
  con unicidad por propietario y clave de idempotencia. Guarda el MIME, la clave
  `pending/<upload_id>` y el vencimiento de cinco minutos. No es el control de
  validación ni reemplaza `upload_control`; una reserva sin PUT no crea objeto
  ni trabajo. La fila se conserva para reintentos y se puede auditar por vencimiento.
- `message_upload_reservation`: conserva cada intento de adjunto de mensaje,
  con unicidad por actor y clave de idempotencia. Almacena destino, nombre
  visible, objeto reservado y vencimiento original (V10). V11 agrega el cierre
  explícito y los metadatos de la primera generación confirmada. Las reservas
  anteriores quedan abiertas y sin generación. La confirmación se coordina con
  un lock de la fila. La reserva es independiente del control de imágenes.
- `message_attachment_cleanup_dispatch`: intención de limpieza admitida con una
  reserva nueva (V13). Su `upload_id` es la identidad estable y `eligible_at`
  conserva el vencimiento de la reserva más 24 horas. La inserción de ambas
  filas usa la misma transacción. El índice ordena por elegibilidad e identidad.
  V14 conserva el próximo despacho, el token y vencimiento de su reserva y la
  última confirmación del broker. El respaldo consulta por próximo despacho.
  V15 registra la decisión de cierre, el próximo intento técnico y el token y
  vencimiento de la reserva de ejecución. Un próximo despacho nulo deja el
  intento en reposo hasta admitir más trabajo.
- `message_attachment_cleanup_recovery`: reserva la ventana de 12 horas del
  barrido para que solo una instancia reclame publicaciones en cada ventana.
- `message_attachment_cleanup_generation`: trabajo durable por bucket y
  generación de una reserva cerrada. El valor cero identifica una consulta
  de metadatos. Las generaciones confirmadas conservan su estado terminal
  para deduplicar eventos tardíos y reentregas.
- `linked_attachment_deletion`: identidad y desenlace durable de la baja de un
  adjunto vinculado a un mensaje borrado (V16). Una fila conserva el comando
  completo para validar reenvíos y reproducir el resultado por `deletion_id`.

## Diagrama de tablas

```mermaid
erDiagram
    avatar_upload_reservation ||..o| upload_control : "upload_id lógico"
    upload_control ||--o{ promotion : upload_id
    upload_control ||--o{ deletion_request : upload_id
    upload_control ||--o| thumbnail_generation : upload_id
    deletion_request ||--o{ deletion_delivery : deletion_id
    message_upload_reservation ||--o| message_attachment_cleanup_dispatch : upload_id
    message_attachment_cleanup_dispatch ||--o{ message_attachment_cleanup_generation : upload_id

    message_attachment_cleanup_dispatch {
        UUID upload_id PK, FK
        TIMESTAMPTZ eligible_at
        TIMESTAMPTZ next_dispatch_at "opcional"
        UUID dispatch_token "opcional"
        TIMESTAMPTZ dispatch_lease_until "opcional"
        TIMESTAMPTZ last_confirmed_at "opcional"
        TEXT closure_state
        TIMESTAMPTZ next_attempt_at "opcional"
        UUID execution_token "opcional"
        TIMESTAMPTZ execution_lease_until "opcional"
        INTEGER execution_failures
    }
    message_attachment_cleanup_recovery {
        BOOLEAN id PK
        TIMESTAMPTZ next_scan_at
    }
    message_attachment_cleanup_generation {
        UUID upload_id PK, FK
        TEXT bucket PK
        BIGINT generation PK
        TEXT state
    }

    avatar_upload_reservation {
        UUID upload_id PK
        TEXT owner "UK compuesta"
        UUID idempotency_key "UK compuesta"
        VARCHAR content_type "PNG, JPEG o WebP"
        TEXT object_key UK "pending/<upload_id>"
        TIMESTAMPTZ expires_at
        TIMESTAMPTZ created_at
    }
    message_upload_reservation {
        UUID upload_id PK
        TEXT actor_id "UK compuesta"
        UUID idempotency_key "UK compuesta"
        UUID server_id "opcional; canal si existe"
        UUID scope_id "canal o conversación"
        TEXT filename
        TEXT object_key UK
        TIMESTAMPTZ expires_at
        BOOLEAN closed
        TEXT confirmed_bucket "opcional"
        BIGINT confirmed_generation "opcional"
        BIGINT confirmed_size_bytes "opcional"
        TIMESTAMPTZ object_created_at "opcional"
    }
    upload_control {
        UUID upload_id PK
        TEXT source_bucket "opcional; UK compuesta"
        TEXT source_object "opcional; UK compuesta"
        BIGINT source_generation "opcional; UK compuesta; positiva"
        TIMESTAMPTZ deletion_requested_at "opcional"
        TIMESTAMPTZ created_at
    }
    promotion {
        UUID promotion_id PK
        UUID upload_id FK
        TEXT destination_bucket
        TEXT destination_object
        BIGINT destination_generation "opcional; positiva"
        TEXT state "UNCERTAIN, COPIED, NOT_COPIED, CLEANED"
        TIMESTAMPTZ created_at
    }
    thumbnail_generation {
        UUID upload_id PK, FK
        JSONB payload "snapshot de coordinación"
    }
    deletion_request {
        UUID deletion_id PK
        UUID upload_id FK
        BIGINT latest_request_no "positivo"
        TIMESTAMPTZ not_before
        JSONB scope "opcional; referencias de versiones conservadas"
        JSONB locations "ubicaciones internas de la familia"
        TEXT state "ACTIVE, EXHAUSTED, COMPLETED"
        TIMESTAMPTZ completed_at "opcional; solo COMPLETED"
        TEXT reason "opcional en SQL"
    }
    deletion_delivery {
        UUID deletion_id PK, FK "PK compuesta"
        BIGINT request_no PK "PK compuesta; positivo"
        UUID event_id UK
        TEXT payload_hash
    }
    inbox {
        TEXT operation_key PK
        TEXT event_id
        TEXT payload_hash
        TEXT state "ADMITTED, COMPLETED, FAILED, CANCELLED"
        INTEGER technical_failures "0 a 5"
        JSONB result "opcional"
        TIMESTAMPTZ recorded_at
        TIMESTAMPTZ next_attempt_at "opcional"
    }
    outbox {
        UUID event_id PK
        TEXT result_key UK
        TEXT event_type
        TEXT exchange_name
        TEXT routing_key
        JSONB payload "objeto"
        TEXT state "PENDING, SENT, EXHAUSTED"
        TIMESTAMPTZ created_at
        TIMESTAMPTZ sent_at "opcional; solo SENT"
    }
    worker_task {
        UUID task_id PK
        TEXT task_key UK
        TEXT kind "VALIDATE_IMAGE, GENERATE_THUMBNAIL, RECOVER_MISSING_THUMBNAILS, DELETE, RECONCILE, PUBLISH_OUTBOX"
        JSONB payload "objeto"
        TIMESTAMPTZ scheduled_at
        TIMESTAMPTZ next_attempt_at "no anterior a scheduled_at"
        TEXT state "READY, RUNNING, COMPLETED, EXHAUSTED"
        INTEGER technical_failures "0 a 5"
        TIMESTAMPTZ last_failure_at "opcional"
        UUID lease_token "solo RUNNING"
        TEXT lease_owner "solo RUNNING"
        TIMESTAMPTZ lease_until "solo RUNNING"
        TIMESTAMPTZ created_at
    }
```

La UK de origen combina bucket/objeto/generación. Esos tres campos están completos
o todos ausentes en un upload ya cancelado. Un upload puede tener varias bajas;
`upload_id` no es único en `deletion_request`.

Relaciones por claves del mensaje/JSON, **sin FK SQL**:

```mermaid
erDiagram
    inbox ||..o| worker_task : "VALIDATE_IMAGE: operation_key = task_key"
    inbox ||..o| outbox : "validacion: operation_key = result_key"
    outbox ||..o{ worker_task : "PUBLISH_OUTBOX: payload.event_id"
    deletion_request ||..o{ worker_task : "DELETE o RECONCILE: payload.deletion_id"
    deletion_delivery ||..o| inbox : "event_id convertido a TEXT"
```
