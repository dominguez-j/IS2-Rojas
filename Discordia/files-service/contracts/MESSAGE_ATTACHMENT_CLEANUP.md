# Cierre de adjuntos abandonados

Messaging implementa el consumidor de cierre. FS admite la intención con la
reserva, publica la señal diferida, consume la decisión de Messaging y borra
por generación. La aceptación en staging queda pendiente.

La señal interna de FS usa `attachment.cleanup.wake.v1` en el exchange directo
diferido y durable `bis.message-attachment-cleanup.delayed.v1`. FS administra
la cola `bis.message-attachment-cleanup.wake.v1`. El JSON lleva `upload_id`, que
también es el identificador AMQP del mensaje. `x-delay` indica en milisegundos
el tiempo hasta la elegibilidad. Un mensaje recuperado ya elegible se publica
sin demora. El consumidor comprueba la fecha persistida y reclama con token y
reserva antes de ejecutar. Si recibe una reentrega durante una reserva vigente,
programa una señal diferida hasta que se pueda reclamar de nuevo.

FS envía el comando por el exchange directo durable
`bis.message-attachment-cleanup.v1`, con routing key `attachment.cleanup.close.v1`.
Messaging administra la cola durable `messaging.message-attachment-cleanup.close.v1`.
El JSON lleva `upload_id`, `actor_id`, `scope_type` (`channel` o `dm`), `scope_id`
y `eligible_at` (RFC 3339). `eligible_at` equivale al vencimiento de la reserva
más 24 horas. Solo la identidad de FS publica este comando.

Messaging decide usando el reloj de PostgreSQL y bloquea la fila que se usa al
vincular un adjunto. Si falta la fila y el intento ya es elegible, la crea con
una marca de cierre para que una preparación tardía encuentre el cierre.

El resultado usa el mismo exchange y la routing key
`attachment.cleanup.closure-result.v1`. FS administra la cola durable
`bis.message-attachment-cleanup.closure-result.v1`. Lleva `upload_id` y `result`.

| Resultado | Significado |
| --- | --- |
| `CLOSED` | Messaging confirmó que el intento venció, nunca se vinculó y quedó bloqueado para vínculos futuros. |
| `LINKED` | Un mensaje ya consumió la preparación, aunque se haya borrado luego. El adjunto queda protegido. |
| `NOT_DUE` | El plazo todavía no venció según Messaging. Reprogramar según el estado durable. |
| `CONFLICT` | Los datos de una preparación existente difieren. Conservar el objeto y registrar el conflicto. |

## Qué confirma `CLOSED`

`CLOSED` es una decisión de Messaging sobre el `upload_id`. Ya venció el plazo
de vinculación, ningún mensaje consumió la preparación y Messaging dejó la
marca `cleanup_closed` en PostgreSQL. Si falta la preparación, crea una fila
cerrada para que una preparación tardía tampoco pueda vincular el archivo.
Si algún mensaje ya usó el adjunto, incluso si luego se borró, la decisión es
`LINKED` y el objeto queda protegido.

El resultado autoriza a FS a continuar la limpieza. FS cierra la reserva y
registra el trabajo en la misma transacción.

## Marcador y baja por generación

El ejecutor compartido con la baja de adjuntos vinculados observa la clave
exacta del intento. Instala un marcador vacío permanente si la clave está
vacía o reemplaza la versión viva con precondición de generación. Antes de
reemplazar una versión, comprueba su procedencia y persiste la generación
observada bajo el token de ejecución. Así puede recuperar la generación
si se pierde la respuesta de GCS.

Los PUT firmados exigen ausencia de una versión viva. Si un PUT gana la
carrera, la escritura del marcador falla por precondición y el siguiente
intento vuelve a observar la clave. Con el marcador vivo, FS borra solo
versiones registradas por bucket, clave y generación exacta. Una generación
ausente se considera resuelta. FS vuelve a verificar el marcador al terminar.
Un marcador incompatible o una versión que no se pueda atribuir conserva
el objeto y deja constancia del fallo de limpieza.

Si Pub/Sub informa una generación válida después del cierre, FS la admite
para compensación de forma idempotente. Las finalizaciones del marcador
permanecen fuera del flujo de confirmación de cargas.

Messaging publica el resultado después del commit y hace ACK al recibir la
confirmación del broker. Si falla el paso técnico, FS conserva la tarea y
reenvía el comando si el resultado no llega. Un comando repetido vuelve a
obtener el resultado a partir de la decisión durable.

En FS, el respaldo cada 12 horas solo despacha o republica tareas elegibles
con su ID original. El consumidor hace ACK después de persistir el avance, el
reintento o el desenlace. Al agotar cinco fallas técnicas emite `ERROR` con
`ATTACHMENT_CLEANUP_ATTEMPTS_EXHAUSTED` después del commit. Ver el
[plan de F8](../docs/plans/MESSAGE_FILE_UPLOAD_PLAN.md#fase-8--limpiar-intentos-y-activar-de-punta-a-punta).
