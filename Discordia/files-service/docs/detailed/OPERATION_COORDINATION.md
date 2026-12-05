# Flujos de archivos y coordinación

FS registra el trabajo durable antes de confirmar la entrada. El procesamiento
asíncrono reclama por identidad con token, lease y reloj de PostgreSQL. Las
operaciones externas quedan fuera de las transacciones. Ver
[despacho y capacidad](PERIODIC_SCHEDULING.md) y [contratos](../../contracts/README.md).

## Alta y validación de imágenes

1. El cliente carga en la clave pendiente de su `upload_id`. La URL PUT V4
   firmada exige `x-goog-if-generation-match: 0`. Pub/Sub entrega `OBJECT_FINALIZE`.
2. FS verifica el aviso, bloquea o crea `upload_control` y admite el inbox y
   `VALIDATE_IMAGE` en el mismo commit. Hace ACK tras la admisión. La identidad
   es `validation:<bucket>:<objeto>:<generación>`. La huella incluye
   `timeCreated` normalizado a microsegundos. Un aviso contradictorio se registra
   como malformado; un duplicado conserva el estado y el presupuesto existentes.
3. El consumidor de LavinMQ reclama por ID. Lee la generación exacta y revisa
   tamaño, firma, estructura y cabeceras sin decodificar todos los píxeles.
   Los límites de 8192 píxeles por eje y 10.000.000 píxeles totales son
   configurables e inclusivos. La lectura acota los bytes comprimidos a
   5.000.000 más un byte de detección de exceso; ese límite no equivale al uso
   de RAM por tarea. Los límites se aplican a la primera imagen del lector.
4. Si el contenido aprueba, FS verifica cancelación y token, registra la promoción
   `UNCERTAIN` antes de copiar y exige la generación de origen y ausencia del
   destino. Ante un 412, comprueba la procedencia de la copia existente. Conserva
   la fuente y registra la generación copiada. La cancelación admitida impide
   autorizar nuevas copias; si una ya iniciada termina tarde, guarda evidencia
   para limpieza.
5. El cierre con token vigente guarda tarea, resultado, inbox y outbox en un
   commit. El primer negativo concluyente genera `REJECTED` sin copiar. Un fallo
   técnico actualiza inbox y tarea con backoff; el agotamiento conserva el fallo
   y no genera un resultado de contenido. Una cancelación tampoco reescribe
   resultados previos. La publicación va por [outbox](OUTBOX_POLLER.md).

La aprobación de avatar admite la tarea de miniatura en el mismo commit cuando
está habilitada. ImageKit transforma la generación validada y FS guarda WebP
en GCS. Ver [miniaturas](THUMBNAILS_DESIGN.md).

## Baja de imágenes por familia

El servicio de perfiles solicita las bajas de avatares y el servicio de
servidores las de emojis y las de íconos de servidor. Cada solicitud lleva una
obligación numerada por `upload_id`.
FS guarda cancelación, obligación, recibo y tarea `DELETE` en un commit antes
del ACK. La familia se resuelve con el tipo de carga y las ubicaciones propias
registradas en origen y promociones. Incluye la clave de miniatura de avatar
aunque nunca se haya generado. Puede admitirse antes de la notificación de alta.

Desde `not_before`, el consumidor de la familia reclama por ID y ejecuta:

1. Instala o recupera marcadores permanentes de cero bytes. Identifican el upload
   y la baja mediante metadatos y el MIME `application/x-bis-deletion-marker`.
   Si existe una imagen propia, la reemplaza con precondición de generación,
   sin dejar vacía la clave. Un marcador válido del mismo upload es equivalente
   aunque cambie su generación.
2. Renueva el lease, lista por las claves exactas y borra generaciones concretas
   autorizadas. Comprueba la procedencia de las versiones de destino contra la
   familia y la generación de origen. Una referencia conflictiva impide confirmar.
   La ausencia de una versión ya borrada es idempotente.
3. Comprueba las barreras y consolida el cierre, recibos, promociones revisadas
   y la confirmación por outbox con token vigente.

Un duplicado conserva el ciclo. Un número mayor se suma al ciclo activo,
reactiva uno agotado o solicita republicar la confirmación estable de uno cerrado.
Preservar los marcadores en IAM, lifecycle y mantenimiento. El cierre físico
se limita a las versiones autorizadas y a las garantías del proveedor sobre
retención. Ver [contrato de baja](../../contracts/AVATAR_DELETION.md).

### Reconciliación de bajas

Bajas de avatares, de emojis, de íconos de servidor y reconciliación tienen flags y colas propios,
y comparten ejecutor. Ante una caída con GCS en vuelo, el reclamo vencido permite
retomar con la misma tarea. El token evita cerrar con una reserva obsoleta, pero
una petición externa ya iniciada puede terminar. Los leases se renuevan entre
fases y carecen de heartbeat continuo.

Con reconciliación habilitada, FS abre dos ventanas compartidas entre réplicas
al inicio y cada 12 horas. Una recupera señales de tareas admitidas. La otra
admite `RECONCILE` para obligaciones activas vencidas sin tarea vigente, en tandas
de hasta 100. El registro de una copia tardía también puede admitir la tarea en
su propio commit. La búsqueda usa estados y ubicaciones persistidas. Un ciclo
agotado requiere una nueva solicitud externa.

## Alta, descarga y baja de adjuntos

- **Alta.** Messaging solicita una [reserva HTTP idempotente](../../contracts/MESSAGE_UPLOAD_RESERVATION.md).
  FS conserva actor, identidad, tamaño y vencimiento, y devuelve el permiso de
  carga firmado. Un consumidor Pub/Sub dedicado [confirma la primera generación
  válida](../../contracts/MESSAGE_UPLOAD_FINALIZATION.md). Messaging [prepara y
  vincula el adjunto](../../contracts/MESSAGE_ATTACHMENT_MESSAGING.md).
- **Descarga.** FS exige una solicitud autorizada y firma la generación vinculada.
  Para canales y mensajes directos se aplican las comprobaciones de acceso y
  vigencia del vínculo del [contrato de descarga](../../contracts/MESSAGE_ATTACHMENT_DOWNLOAD.md).
- **Baja.** Messaging decide el [cierre de reservas abandonadas](../../contracts/MESSAGE_ATTACHMENT_CLEANUP.md)
  o solicita la [baja física de un adjunto vinculado](../../contracts/LINKED_ATTACHMENT_DELETION.md).
  FS conserva trabajo durable, verifica identidades y generaciones y comunica el
  resultado según cada contrato. El corte de esos flujos se sigue en el
  [plan de adjuntos](../plans/MESSAGE_FILE_UPLOAD_PLAN.md).

[Configuración de los flujos](CONFIGURATION.md) · [Esquema PostgreSQL](DATABASE_SCHEMA.md)
