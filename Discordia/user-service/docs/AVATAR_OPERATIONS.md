# Avatares: flujos, fallas y recuperación

Reglas vigentes: [ADR 0008](adr/0008-avatar-upload-family-and-durable-outbox.md).

## Carga y selección

1. El propietario solicita una URL. La firma ocurre fuera de la transacción.
2. Se registra el intento y su secuencia antes de devolver la URL al cliente.
3. El cliente carga directamente a GCS; eso no actualiza todavía el avatar.
4. BIS comprueba el archivo y, si aprueba, promueve la copia antes de publicar resultado.
5. Perfiles bloquea al propietario, relee el intento y aplica el resultado junto al inbox.
   El ACK del consumidor sucede después del commit.

La aprobación más reciente por secuencia gana, no el mensaje que llega último.
Una carga pendiente o rechazada no desplaza al avatar actual. Reemplazar el vigente
solicita la baja de su upload. Duplicados no repiten efectos; contradicciones van a DLQ.
Si falla firma o registro, no se entrega una URL como autorización exitosa.
GET sigue firmando la generación aprobada; no descarga ni transporta sus bytes.

## Vencimiento y cancelación

El plazo por defecto es vencimiento de la URL más 24 horas, sin período adicional.
Al alcanzarlo sin resultado, se conserva el avatar actual y se cancela la carga esperada.
cancelled_at distingue cancelación irreversible de otros usos de EXPIRED.
Cancelación, obligación de baja y avatar_outbox se confirman juntos.
El handler también verifica el plazo al recibir un resultado: no depende de que
el job ya haya corrido. La aprobación tardía queda registrada, pero no seleccionada.
El usuario tiene que solicitar una nueva carga para volver a intentarlo.

Si la transacción falla, todo revierte y el job puede recuperarla. El trabajo se
consulta por lotes y se serializa con el mismo lock del propietario usado por resultados.

## DELETE y baja lógica

DELETE retira el avatar vigente y cancela las cargas anteriores todavía elegibles,
solicitando una baja por cada upload aunque no tenga resultado. La barrera de secuencia
impide restauraciones tardías. Repetir DELETE no duplica obligaciones.

La baja lógica del usuario NO solicita limpieza, NO cancela intentos y NO modifica
la elección que produciría una aprobación normal. Rechazos, reemplazos y vencimientos
siguen teniendo sus efectos habituales, independientemente del estado de cuenta.
No se permite por eso acceder a APIs que exigen un usuario activo.

## Publicación y reintentos: dos niveles distintos

**Transporte:** avatar_outbox guarda el mensaje estable. Un poller reclama solo la
capacidad disponible, usando SKIP LOCKED, token y reserva. Publica fuera de transacción
y exige confirm sin retorno. Un confirm acredita aceptación del broker, no baja física.

Si falla, conserva el event_id y espera 10, 20, 40, 80, 160 segundos y luego un máximo
de 5 minutos. Después de cinco fallos se alerta, pero no se abandona el mensaje.
Una caída antes de confirmar permite otra publicación al vencer la reserva. Puede
haber duplicados, incluso si el broker aceptó y después falló guardar published_at.
Token obsoleto no puede completar ni registrar un fallo nuevo.

**Obligación:** después de una publicación confirmada, perfiles espera por defecto
24 horas desde max(not_before, published_at). Si falta confirmación, crea otro
request_no y otro event_id, conservando deletion_id, upload_id, motivo y fecha.
No genera ciclos por un mensaje todavía sin publicar ni una ráfaga por días omitidos.
BIS admite el mensaje antes del ACK; luego borra mediante sus tareas durables.
Sus cinco fallos técnicos por ciclo no son cinco reentregas del broker.

BIS conserva barreras permanentes en sus ubicaciones, limpia versiones autorizadas
y guarda confirmación más outbox. La confirmación v2 se consume junto a su inbox
en una transacción de perfiles. Una confirmación conocida de un ciclo anterior
puede cerrar la obligación actual; duplicados no la reabren.

## Configuración y diagnóstico

ContractVault contiene valores de protocolo. ConfigVault contiene ubicaciones,
cuenta firmante y parámetros no sensibles. SecretVault delega en ADC para credenciales;
el broker sigue usando su configuración Spring. No imprimir credenciales, URLs o payloads.

Defaults del publicador: polling 1s, concurrencia 2, reserva 2m, confirm 5s.
La reserva debe superar dos veces el timeout de confirm. El semáforo solo limita
una instancia; PostgreSQL coordina varias. No se usan virtual threads.

Revisar avatar_outbox (published_at, attempts, next_attempt_at, lease_until),
avatar_deletions (request_number, retry_after, completed_at) y las DLQ.
El historial legacy permanece en outbox_events y avatar_outbox_legacy_source.
Un published_at nulo legacy no implica trabajo pendiente del publicador compartido.

Mensajes inválidos/conflictivos no se reinyectan automáticamente. Para fallas
transitorias en DLQ, resolver la causa, revisar el mensaje sin divulgar su contenido
y reentregar conservando identidad. No dar de baja una obligación por un error técnico.

## Corte coordinado

Detener los productores/jobs y publicadores afectados y respaldar las bases.
Verificar que las colas legacy estén vacías; no purgarlas automáticamente.
Aplicar las migraciones nuevas, revisar el conteo de obligaciones pendientes y sus
nuevos eventos v3. Los mensajes ajenos a avatares y los originales permanecen intactos.
Las obligaciones legacy causadas exclusivamente por OWNER_INACTIVE se retiran con
withdrawn_at, sin marcar borrado completado ni publicar de nuevo esa causa. No se
restauran automáticamente imágenes ya eliminadas por ejecuciones históricas.
Los inconsistentes abortan la migración para revisión, sin descartar filas.

Actualizar los bindings a avatar.delete.v3 y avatar.deleted.v2. Declarar las nuevas
colas/DLQ antes de publicar; las colas antiguas se conservan. Habilitar primero los
receptores compatibles y luego publicadores/jobs. No arrancar con mensajes legacy en tránsito.
Una migración aplicada requiere su propio procedimiento de reversión; no basta
con volver al binario anterior ni ejecutar clean o down sobre volúmenes.
## Tablas del flujo

| Tabla | Qué representa |
|---|---|
| `avatar_uploads` | Cada carga solicitada y su resultado; `cancelled_at` impide volver a seleccionarla tras cancelarla. |
| `avatar_settings` | Preferencias visuales y secuencia de eliminación que bloquea restauraciones tardías. |
| `avatar_deletions` | Una obligación de limpiar una carga, su solicitud actual y la confirmación física. `withdrawn_at` retira pedidos históricos causados solo por baja lógica, sin fingir una eliminación. |
| `avatar_outbox` | Cada mensaje de baja inmutable y el estado recuperable de su publicación. |
| `avatar_outbox_legacy_source` | Vínculo de auditoría entre el mensaje nuevo y los eventos originales, que siguen intactos. |
| `avatar_validation_inbox` / `avatar_deletion_inbox` | Resultados ya aplicados para no repetir efectos ante reentregas. |

Una confirmación de número anterior se acepta si existe su solicitud durable en
el outbox propio o en los eventos originales vinculados. Los huecos de numeración
no se consideran solicitudes conocidas.

## Evidencia de pruebas

Ver [verificación y hallazgos de dependencias](AVATAR_VERIFICATION.md).
Las pruebas no autorizan por sí mismas el despliegue ni sustituyen el corte coordinado.
