# Modelo de datos de la firma delegada de avatares

Vista lógica de las tablas que participan en la migración de firma de avatares
desde User Service (US) hacia Files Service (FS). La tabla
`FS_AVATAR_UPLOAD_RESERVATION` es la única nueva y todavía no está implementada.

## Criterios del diagrama

- Las relaciones continuas son claves foráneas dentro del mismo servicio.
- Las relaciones punteadas son referencias lógicas entre servicios o por
  payload. **No son claves foráneas entre US y FS.**
- La única identidad compartida es `upload_id`.
- US conserva la autorización, la secuencia, el estado y el recorte. FS conserva
  la reserva, la validación, la promoción, la miniatura y la baja.
- US no compara el bucket de destino de una aprobación con una variable local.
  FS es la autoridad del bucket; US conserva la referencia recibida y valida la
  forma `avatars/<upload_id>`.

## DER

```mermaid
erDiagram
    %% ===== User Service =====
    US_USERS ||--o{ US_AVATAR_UPLOADS : "username"
    US_USERS ||--o| US_AVATAR_SETTINGS : "username"

    US_AVATAR_UPLOADS ||--o| US_AVATAR_THUMBNAILS : "upload_id"
    US_AVATAR_UPLOADS ||--o{ US_AVATAR_VALIDATION_INBOX : "upload_id"
    US_AVATAR_UPLOADS ||..o{ US_AVATAR_DELETIONS : "upload_id (sin FK)"
    US_AVATAR_DELETIONS ||--o{ US_AVATAR_OUTBOX : "deletion_id"

    %% ===== Puente entre servicios =====
    US_AVATAR_UPLOADS ||..o| FS_AVATAR_UPLOAD_RESERVATION : "upload_id; 1:0..1 lógico"
    FS_AVATAR_UPLOAD_RESERVATION ||..o| FS_UPLOAD_CONTROL : "upload_id; aparece con OBJECT_FINALIZE"

    %% ===== Files Service =====
    FS_UPLOAD_CONTROL ||--o{ FS_PROMOTION : "upload_id"
    FS_UPLOAD_CONTROL ||--o{ FS_DELETION_REQUEST : "upload_id"
    FS_UPLOAD_CONTROL ||--o| FS_THUMBNAIL_GENERATION : "upload_id"
    FS_UPLOAD_CONTROL ||..o{ FS_WORKER_TASK : "task_key / payload"

    US_USERS {
        varchar username PK
    }

    US_AVATAR_SETTINGS {
        varchar username PK
        varchar fallback_color
        bigint removed_through_sequence
    }

    US_AVATAR_UPLOADS {
        uuid upload_id PK
        varchar username FK "users.username"
        bigint request_sequence UK
        varchar pending_bucket "respuesta de FS"
        varchar pending_object UK "pending/<upload_id>"
        varchar status "UNCONFIRMED|VALID|EXPIRED|REJECTED"
        varchar validated_bucket "referencia recibida de FS"
        varchar validated_object
        bigint validated_generation
        timestamptz confirmation_deadline
    }

    US_AVATAR_THUMBNAILS {
        uuid upload_id PK "FK avatar_uploads"
        varchar status "AVAILABLE|FAILED|INVALIDATED"
        varchar thumbnail_bucket "referencia recibida de FS"
        varchar thumbnail_object
        bigint thumbnail_generation
    }

    US_AVATAR_VALIDATION_INBOX {
        uuid event_id PK
        uuid upload_id FK
    }

    US_AVATAR_DELETIONS {
        uuid deletion_id PK
        uuid upload_id "sin FK, por diseño"
        bigint request_number
        timestamptz not_before
        timestamptz completed_at
    }

    US_AVATAR_OUTBOX {
        uuid event_id PK
        uuid deletion_id FK
        varchar event_type
        text payload
        timestamptz published_at
    }

    FS_AVATAR_UPLOAD_RESERVATION {
        uuid upload_id PK "nueva tabla"
        text owner
        uuid idempotency_key "UK compuesta con owner"
        varchar content_type
        text object_key UK "pending/<upload_id>"
        timestamptz expires_at
        timestamptz created_at
    }

    FS_UPLOAD_CONTROL {
        uuid upload_id PK
        text source_bucket
        text source_object
        bigint source_generation
        timestamptz deletion_requested_at
    }

    FS_PROMOTION {
        uuid promotion_id PK
        uuid upload_id FK
        text destination_bucket
        text destination_object
        bigint destination_generation
        text state "UNCERTAIN|COPIED|NOT_COPIED|CLEANED"
    }

    FS_DELETION_REQUEST {
        uuid deletion_id PK
        uuid upload_id
        text upload_kind "AVATAR|EMOJI"
        bigint latest_request_no
        timestamptz not_before
        text state "ACTIVE|EXHAUSTED|COMPLETED"
    }

    FS_THUMBNAIL_GENERATION {
        uuid upload_id PK "FK upload_control"
        jsonb payload
    }

    FS_WORKER_TASK {
        uuid task_id PK
        text task_key UK
        text kind
        jsonb payload
        text state "READY|RUNNING|COMPLETED|EXHAUSTED"
    }
```

## Recorrido

1. US pide la reserva a FS. FS inserta `avatar_upload_reservation` y devuelve
   `upload_id`, `object_reference` con `pending/<upload_id>`, URL y vencimiento.
2. US inserta `avatar_uploads` con ese `upload_id`, el bucket y la clave
   pendientes recibidos, y estado `UNCONFIRMED`.
3. El cliente hace el PUT. Cuando GCS notifica `OBJECT_FINALIZE`, FS crea
   `upload_control` con la generación exacta y, si aprueba, registra
   `promotion`.
4. FS publica el resultado. US lo consume, valida que el origen coincida con el
   intento registrado, guarda `validated_*` y actualiza la selección.
5. La miniatura llega como evento independiente y se guarda en
   `avatar_thumbnails` con la referencia recibida.
6. Para una baja, US publica desde `avatar_outbox`. FS la consume y registra
   `deletion_request`; la relación con `US_AVATAR_DELETIONS` es lógica por
   `upload_id`.
7. `US_AVATAR_VALIDATION_INBOX` deduplica eventos. FS coordina el trabajo con
   `worker_task`, `inbox` y `outbox`; esas tablas se relacionan por payload o
   `event_id`, no por FK, y por eso no se dibujan como aristas.

## Configuración de buckets

- `GCS_VALIDATED_BUCKET` y `GCS_PENDING_BUCKET` son configuración del firmante
  local. El dominio de US no las usa para validar eventos.
- US conserva `pending_bucket`, `validated_bucket` y `thumbnail_bucket` como
  datos persistidos de la referencia que recibió.
- En modo de firma remota, FS valida el bucket de descarga y el de pendientes.
  US no necesita exigir esas variables para arrancar.
- `GCS_SIGNER_SERVICE_ACCOUNT` también queda asociada únicamente al firmante
  local.

## Nota sobre nombres

El plan de FS usa `request_id` al describir la unicidad de la reserva. En el
DER se usa `idempotency_key` porque el patrón vigente de adjuntos identifica la
reserva por `(actor_id, idempotency_key)`. Si se necesita un `request_id`
externo distinto, debe agregarse explícitamente.
