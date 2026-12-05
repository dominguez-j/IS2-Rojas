# JIRA-369 · Fencing, confirmación y replay de adjuntos

## Alcance y seguimiento

FS conservará un marcador en la clave de cada adjunto que se da de baja o cuya
reserva se cierra por abandono. La confirmación del archivo se publicará por
outbox y podrá reproducirse a pedido de Messaging. Para nuevas firmas,
Messaging será autoridad sobre la vigencia del vínculo en canal y DM.

**B** indica una tarea bloqueante y **NB** una no bloqueante. Empezar por las
pruebas, implementar el cambio mínimo y volver a verificar después de refactorizar.
Marcar con evidencia y registrar el motivo de los NB diferidos. Los contratos
enlazados describen el comportamiento vigente hasta que se implemente el cambio.

[Baja física](../../contracts/LINKED_ATTACHMENT_DELETION.md) ·
[Cierre de reservas](../../contracts/MESSAGE_ATTACHMENT_CLEANUP.md) ·
[Descarga](../../contracts/MESSAGE_ATTACHMENT_DOWNLOAD.md) ·
[Outbox](../detailed/OUTBOX_POLLER.md)

## Garantías externas y cadencias acordadas

| Responsable | Garantía |
| --- | --- |
| Messaging | Confirma en la misma transacción el borrado lógico del mensaje y el comando durable de baja. Dispara el envío por LavinMQ después del commit. Retira el PUT previo de revocación antes de que FS retire el endpoint. |
| Messaging | Mantiene el respaldo semanal para órdenes de baja todavía pendientes de publicación. El mismo barrido de replay de 12 horas atiende confirmaciones de carga pendientes y bajas ya publicadas sin resultado. Si ambos procesos coinciden, comparten coordinación por obligación y respetan las reservas y fechas elegibles. |
| Messaging | Persiste la confirmación o la baja antes del ACK. Aplica por identidad y conserva la exclusión de mensajes borrados. El replay de baja reenvía el comando con el mismo `deletion_id` y puede recuperar su admisión o su resultado. |
| LavinMQ | Colas durables, mensajes persistentes, confirmación de publicación y detección de mensajes sin ruta. Los permisos del broker restringen cada dirección al productor autorizado. |
| GCS | El PUT firmado exige `if-generation-match: 0`. La identidad de FS necesita observar y reemplazar la generación exacta, listar y borrar versiones autorizadas y conservar el marcador fuera de reglas de lifecycle que lo eliminen. La política de retención y soft delete gobierna la liberación de espacio. |

## Fase 1 · Retirar la revocación previa de descargas

**Estado.** Implementada y verificada localmente en FS. Pasaron 364 pruebas
con PostgreSQL y LavinMQ, Spotless y el control de cobertura. El despliegue
coordinado y la aplicación de V24 en el entorno destino quedan pendientes.

**Problema.** La llamada previa de Messaging a FS puede bloquear un adjunto antes
de que el borrado lógico se confirme. Se acepta que una descarga en vuelo que ya
obtuvo autorización pueda terminar.

**Propuesta.** Usar el estado confirmado del mensaje en Messaging en cada emisión
de URL. Para canales, conservar también la consulta vigente de permisos a Servers
Service. Retirar la ruta de revocación y el campo persistido con despliegue ordenado.

- [x] **B · 1.1 · Pruebas de contrato.** Cubren canal y DM vigentes, adjuntos pendientes, accesos denegados y vínculo borrado. En canal, la prueba simula el commit durante la firma: la solicitud autorizada termina y la siguiente recibe `404`. El contrato documenta la vigencia de las URLs.
- [x] **B · 1.2 · Retiro de código.** Se retiraron el PUT, su autorización específica, el caso de uso y la segunda lectura. FS comprueba el cierre de la reserva, la generación confirmada y las autoridades de descarga.
  - [x] **B · 1.2.1 · Esquema.** V24 retira `download_revoked` y se verifica con PostgreSQL local. V12 conserva el historial de migraciones.
  - [ ] **B · 1.2.2 · Corte coordinado.** Desplegar Messaging sin el PUT y luego FS con Flyway deshabilitado. Aplicar V24 después de retirar las revisiones de FS que dependen de la columna. Verificar el flujo de descarga en el entorno destino.
- [x] **NB · 1.3 · Refactor.** Las pruebas comparten el armado del caso de uso y las aserciones de rechazo. Los casos de canal y DM ejercitan sus autoridades por separado.

## Fase 2 · Instalar el fence y borrar por generación

**Estado.** Implementada y verificada localmente. Pasaron 370 pruebas con
PostgreSQL y LavinMQ, dobles de GCS, Spotless y el control de cobertura.

**Problema.** Una clave vacía puede aceptar un PUT tardío con una firma que todavía
está vigente, tanto en una baja vinculada como en una reserva abandonada.

**Propuesta.** Cerrar la reserva de forma durable, instalar un marcador permanente
en la misma clave con una precondición de generación y resolver las generaciones
autorizadas, preservando el marcador.

- [x] **B · 2.1 · Pruebas locales.** Cubren clave vacía, objeto presente, PUT que gana la carrera, respuesta incierta al instalar el marcador, reentrega y procedencia incompatible.
  - [ ] **B · 2.1.1 · Aceptación con GCS.** Probar un PUT firmado aún vigente después de instalar el marcador. Debe fallar por precondición. Verificar también la retención del bucket y el corte sin consumidores antiguos de limpieza.
- [x] **B · 2.2 · Adaptador de almacenamiento.** Observa la clave exacta y crea o reemplaza el marcador con precondición. El reintento vuelve a observar. Verifica que el marcador esté vacío y que su tipo y metadatos correspondan al intento.
  - [x] **B · 2.2.1 · Origen y limpieza.** Persiste la generación observada antes de reemplazarla y borra por generación exacta. Una versión incompatible o un marcador ajeno conserva el objeto y registra un fallo.
  - [x] **B · 2.2.2 · Coordinación.** Los dos flujos usan el ejecutor de limpieza con token y reserva. El cierre del trabajo requiere verificar el marcador y resolver las generaciones registradas.
  - [x] **B · 2.2.3 · Finalización tardía.** Pub/Sub confirma la recepción del marcador sin iniciar trabajo de carga. Una generación válida de una reserva cerrada sigue entrando por compensación.
- [x] **NB · 2.3 · Refactor.** Adjuntos e imágenes comparten la baja exacta de GCS. Cada flujo conserva sus reglas de procedencia y diagnóstico.

## Fase 3 · Publicar la confirmación mediante outbox

**Estado.** Implementada y verificada localmente. Pasaron 372 pruebas,
Spotless, el control de cobertura y la validación de AsyncAPI.

**Problema.** La generación confirmada queda guardada en FS y Messaging depende
de consultar su estado para conocerla.

**Propuesta.** Guardar confirmación, evento y tarea `PUBLISH_OUTBOX` en la misma
transacción. Reutilizar el disparo poscommit y el respaldo de FS de 12 horas.

- [x] **B · 3.0 · Contrato compartido.** Queda definido
  `MessageAttachmentUploadConfirmed.v1` con el DTO, la topología y las garantías
  del [aviso de confirmación a Messaging](../../contracts/MESSAGE_ATTACHMENT_UPLOAD_CONFIRMED.md).
- [x] **B · 3.1 · Pruebas de entrega.** PostgreSQL verifica duplicados, rollback conjunto y recuperación de una publicación pendiente. Se simularon retorno sin ruta y pérdida del confirm. Los reenvíos conservan la identidad y el cuerpo.
- [x] **B · 3.2 · Admisión.** La primera confirmación registra la generación, el aviso con fecha UTC y la tarea `PUBLISH_OUTBOX` en una transacción. El ACK de Pub/Sub sigue a ese commit.
- [x] **B · 3.3 · Publicación.** AsyncAPI incluye el evento. Usa el publicador compartido, confirms, reintentos y el respaldo de 12 horas. Funciona con la confirmación de adjuntos habilitada sin activar los flujos de imágenes.
  - [ ] **B · 3.3.1 · Corte coordinado.** Verificar permisos y binding con el consumidor de Messaging en el entorno de destino antes de habilitar la publicación.
- [x] **NB · 3.4 · Refactor.** La creación de entradas pendientes se comparte con resultados de validación y baja. Cada contrato conserva su serialización y destino.

## Fase 4 · Responder replays de confirmación y baja

**Estado.** Implementada y verificada localmente. Pasaron 378 pruebas con
PostgreSQL y LavinMQ, Spotless, cobertura y validación de AsyncAPI. La prueba
con ambos servicios queda en la fase 5.

**Problema.** Una publicación confirmada por el broker puede haberse perdido para
Messaging. También puede perderse la admisión del comando de baja.

**Propuesta.** Deducir el resultado desde el estado durable y reactivar su
publicación por identidad. Usar el replay de baja existente por `deletion_id`,
con el significado de éxito de la fase de fencing.

- [x] **B · 4.1 · Casos de contrato.** Cubren solicitudes duplicadas y concurrentes, confirmación ya enviada, carga pendiente, reserva desconocida o cerrada y baja pendiente o completada. Las pruebas del receptor cubren identidad AMQP, ACK y reentrega acotada.
- [x] **B · 4.2 · Confirmación.** Implementado el [contrato de replay](../../contracts/MESSAGE_ATTACHMENT_UPLOAD_CONFIRMED.md#replay-de-la-confirmación). El evento enviado y una sola tarea nueva se reactivan en el mismo commit. Los reenvíos conservan identidad y cuerpo. El cierre se responde desde la reserva durable.
- [x] **B · 4.3 · Baja.** El mismo `deletion_id` despierta el trabajo pendiente o reenvía el resultado persistido. La prueba comprueba que el replay terminal conserva el resultado sin repetir la baja en GCS.
- [x] **NB · 4.4 · Refactor.** La reapertura de la fila outbox usa la misma transición para adjuntos y bajas de imágenes. Cada flujo conserva sus reglas de reclamo e identidad.

## Fase 5 · Verificar el corte entre servicios

**Problema.** La compatibilidad de despliegue y la recuperación ante caídas dependen
de las revisiones y rutas activas.

**Propuesta.** Verificar en staging el retiro de la revocación y las garantías de
baja y confirmación sin consultas frecuentes de PostgreSQL.

- [ ] **B · 5.1 · Cortes.** Verificar en orden el retiro del cliente HTTP en Messaging, el retiro del endpoint y acceso a la columna en FS, y la migración. Comprobar identidad de servicio al preparar cargas, en autorización de descarga y en AMQP.
- [ ] **B · 5.2 · Matriz de fallos.** Reproducir caída de Messaging después del commit de borrado, pérdida de los avisos de validación y baja, reentrega y cierre tardío. Verificar fencing de adjuntos vinculados y abandonados con el bucket de staging.
  - [x] **B · 5.2.1 · Aceptación local de FS.** Recorrer HTTP, consumidores y outbox de FS con PostgreSQL y LavinMQ descartables y dobles de Messaging, Servers Service, Pub/Sub y GCS. Cubrir canal y DM, autorización y descarga, replay de confirmación y baja, limpieza de reservas abandonadas, rechazo de una carga tardía y reintento tras restaurar un binding ausente. Ejecutar con `mvnw -Dbis.test.lavinmq=true verify`.
- [ ] **B · 5.3 · Evidencia.** Registrar Maven Wrapper, tests, Spotless, cobertura y verificaciones de integración. Medir esperas de replay, pendientes y recuperaciones según la cadencia. Verificar que las consultas en reposo correspondan a los respaldos previstos.
- [ ] **NB · 5.4 · Refactor.** Consolidar ayudantes de fixtures para las pruebas de carreras y reentregas.
