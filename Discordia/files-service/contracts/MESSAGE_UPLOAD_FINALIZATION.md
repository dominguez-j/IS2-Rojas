# Confirmación de carga de un adjunto

Google Cloud Storage → FS mediante una suscripción pull dedicada al bucket
privado de adjuntos. FS requiere `OBJECT_FINALIZE` con formato `JSON_API_V1`.
Los atributos `bucketId`, `objectId` y `objectGeneration` deben coincidir con
`bucket`, `name` y `generation` del payload. El payload también contiene
`size` como entero decimal en texto y `timeCreated` en RFC 3339. La generación
es un entero positivo representable como `long`. El tamaño válido es de 1 a
30.000.000 bytes inclusive. Ver [AsyncAPI](asyncapi.yaml).

| Entrada | Efecto y respuesta |
| --- | --- |
| Primera generación válida del bucket y clave exactos, con reserva abierta | Guarda bucket, generación, tamaño, fecha de creación y el aviso para Messaging con su tarea de outbox. ACK tras commit. |
| Duplicado de la misma generación y metadatos | Conserva el resultado. ACK tras verificarlo. El ID de entrega de Pub/Sub puede cambiar. |
| Generación o metadatos en conflicto, u objeto sin reserva | Conserva el estado y envía ACK. |
| Generación de una carga válida en una reserva cerrada | Conserva el cierre y registra la generación para limpieza cuando el flujo está habilitado. ACK tras commit. |
| Marcador vacío de baja con el tipo y los metadatos de la reserva | ACK sin admitir confirmación ni limpieza del marcador. |
| Evento ajeno o inválido | Descarta sin cambiar el intento y envía ACK. |
| Error técnico de persistencia, incluido un commit incierto | NACK para permitir reentrega idempotente. |

El vencimiento de la reserva impide emitir otra URL para ese intento. Una
finalización válida puede recibirse después del vencimiento y confirmar una
reserva abierta. La limpieza usa un cierre explícito. Una reserva cerrada
permanece cerrada ante cualquier entrega posterior. La asociación a un mensaje y
el [aviso a Messaging](MESSAGE_ATTACHMENT_UPLOAD_CONFIRMED.md) tienen sus propios contratos.
