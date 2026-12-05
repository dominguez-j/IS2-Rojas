# Solicitud de eliminación por carga

El servicio de perfiles → FS. Exchange `avatar.commands`; routing key `avatar.delete.v3`;
cola FS `bis.avatar.deletion.v3`, DLQ `bis.avatar.deletion.v3.dlq`, exchange DLQ `avatar.dlx`.

```json
{
  "event_id": "7e2145d1-b5de-4825-b812-37c3fe225210",
  "event_type": "AvatarObjectsDeletionRequested.v3",
  "deletion_id": "f7621876-d288-4dd9-938b-d945cb26e052",
  "request_no": 1,
  "upload_id": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "reason": "REMOVED",
  "not_before": "2026-10-15T12:06:00Z"
}
```

Todos los campos son obligatorios; no se admiten campos adicionales.
UUID válidos; `request_no` entero positivo; `reason` no vacío de hasta 200 caracteres.
Fecha UTC, normalizada a microsegundos. `not_before` conserva el vencimiento real
de la URL de carga más el margen de seguridad (un minuto por defecto).
No se envían buckets, claves ni generaciones. El permiso cubre la familia completa
del upload en las ubicaciones administradas por FS, no otros uploads del usuario.

FS puede recibir la baja antes de la carga o de su notificación. Registra cancelación,
obligación, inbox y tarea antes del ACK; no llama a GCS durante esa transacción.
Al llegar `not_before` instala barreras permanentes y descubre/borra versiones concretas.
Las copias deben tener procedencia coherente del mismo upload. Un objeto dudoso no
autoriza borrado ni confirmación de éxito. Las claves exactas y UUID no se reutilizan.

Reentrega: mismo `event_id` y contenido. Nuevo ciclo: nuevo `event_id`, número mayor
y mismo `deletion_id`, `upload_id`, motivo y fecha. Duplicados no reinician intentos.
Tras cinco fallos técnicos por ciclo, FS conserva el agotamiento; perfiles solicita
otro ciclo si falta confirmación. Una baja ya terminada republica su resultado estable.
ACK acredita admisión, no limpieza terminada.

FS acepta únicamente el contrato descrito; no convierte otras versiones al recibir.
