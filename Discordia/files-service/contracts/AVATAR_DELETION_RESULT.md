# Confirmación de eliminación por carga

FS → el servicio de perfiles. Exchange `avatar.events`; routing key `avatar.deleted.v2`.
El consumidor administra su cola y DLQ.

```json
{
  "event_id": "d8118b8a-2c0b-4aec-a55e-2fcfdcdfa62e",
  "event_type": "AvatarObjectsDeletionCompleted.v2",
  "deletion_id": "f7621876-d288-4dd9-938b-d945cb26e052",
  "upload_id": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "request_no": 1,
  "outcome": "COMPLETED",
  "completed_at": "2026-10-15T12:06:03Z"
}
```

Todos los campos son obligatorios. No contiene objetos ni referencias del proveedor.
La identidad corresponde a la obligación; el número identifica una solicitud conocida.
Puede confirmar un número anterior al último solicitado. `COMPLETED` significa que
FS limpió las versiones autorizadas de la familia, resolvió promociones anteriores
y comprobó sus marcadores permanentes. No significa purga irreversible de soft delete,
retención del proveedor ni revocación instantánea de URLs o bytes ya descargados.

Resultado, inbox, outbox y tarea de publicación se consolidan juntos. El evento conserva
`event_id`, contenido y `completed_at` al republicarse. Publisher confirm solo acredita
aceptación por el broker. Perfiles registra la confirmación y su inbox antes de ACK.

No se emite éxito por agotamiento técnico. Si falta confirmación, perfiles solicita
otro ciclo; una baja completada puede republicarse sin repetir GCS. No se ofrece SLA
durante caídas prolongadas ni publicación exactamente una vez.
