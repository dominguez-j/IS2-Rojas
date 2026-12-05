# JIRA-369 · Completar la API de adjuntos de mensajes

## Alcance y seguimiento

Cambios previstos en Messaging Service (MS) para canales de texto y DMs. Se conserva un adjunto como máximo. **B** indica una tarea bloqueante y **NB** una no bloqueante. Empezar por el comportamiento observable y las pruebas, implementar el cambio mínimo y volver a verificar tras un refactor. Marcar cada casilla con evidencia. Anotar junto al ítem el motivo y el impacto de cualquier NB pendiente.

[Contrato actual en README](../../README.md#preparar-la-carga-de-un-adjunto) · [Mensajería en tiempo real](../adr/ADR-011_Mensajeria_Tiempo_Real.md) · [Entrega en vivo best effort](../adr/ADR-013_Sin_Outbox_Eventos_Mensajeria.md)

## Decisiones de contrato propuestas

- **Nombre.** `filename` sigue siendo obligatorio en `attachment.prepare`. MS lo recibe y se lo pasa a FS. En `prepared_message_attachments` se propone una columna de presentación `filename` que admite NULL para preparaciones anteriores y filas de cierre sin nombre. Para nuevas preparaciones exitosas, la aplicación exige el nombre. En la salida, el campo opcional es `attachment.filename`: si hay adjunto y se conoce el nombre, se incluye. Si falta el dato, se omite la propiedad y el cliente puede mostrar «Archivo adjunto». El objeto `attachment` sigue siendo opcional para mensajes de texto y tombstones. `messages.attachment_upload_id` sigue siendo la referencia del mensaje. No se duplica el nombre en `messages`.
- **Contenido.** `content` conserva el tipo string y puede ser `""` si se vincula un adjunto válido. La ausencia de archivo se representa omitiendo `attachmentUploadId` o con `null`. El límite vigente del texto y el mínimo de **1 byte** del archivo se mantienen. Texto compuesto solo por espacios cuenta como vacío. No se introduce texto de reemplazo persistido.
- **Disponibilidad.** FS es autoridad sobre la validación de la generación. MS es autoridad sobre el vínculo y la visibilidad del mensaje. La confirmación puede llegar antes o después de vincular el adjunto. MS puede publicar el mensaje con estado `pending` y converger luego a `confirmed`. La autorización de descarga sigue perteneciendo al circuito de descarga y se comprueba en cada intento.

## Garantías acordadas con FS

Las garantías de esta sección corresponden al diseño de la próxima entrega.
El [contrato AMQP de confirmación](../../README.md#confirmación-asíncrona-de-la-carga)
define el evento, el DTO y la topología compartida.

| Garantía | Propuesta para la integración |
| --- | --- |
| Qué acredita la confirmación | FS confirma una generación después de verificar el objeto de la reserva y persistir el resultado. Para este flujo, validar significa confirmar el objeto y las condiciones de la carga del adjunto. El evento no acredita permisos de lectura. |
| Descarga | Durante cada solicitud de firma, FS consulta a MS si el vínculo sigue vigente. En canal también consulta a Servers Service. El commit del borrado lógico de MS marca el corte de autorización y se acepta la ventana de las solicitudes que ya habían obtenido autorización. |
| Baja física | FS admite el comando por `deletion_id`, cierra la reserva, instala un fence permanente en la clave y resuelve las generaciones autorizadas antes de informar `COMPLETED`. Aplica fencing a adjuntos vinculados y abandonados. Una baja repetida conserva su identidad y permite recuperar el resultado durable. |
| Contrato AMQP | `MessageAttachmentUploadConfirmed.v1` incluye `event_type`, `event_id`, `upload_id`, `generation` y `confirmed_at` UTC. La identidad de publicación, el evento y la reserva comparten el mismo UUID. El emisor debe estar autorizado por la topología de LavinMQ. |
| Entrega habitual | Publicación poscommit desde el outbox durable de FS, con mensajes persistentes hacia una cola durable de MS, publisher confirm y detección de mensajes sin ruta. FS reintenta fallos de publicación y el confirm del broker cierra la publicación. MS confirma su entrega AMQP tras guardar el resultado y recupera avisos perdidos por replay. El objetivo de latencia normal se valida en staging. |
| Recuperación | FS conserva el resultado de validación y el resultado de baja aunque se pierda una entrega. Cada 12 horas, MS pide por LavinMQ replay de las validaciones pendientes de adjuntos vinculados y visibles, y reenvía las bajas ya publicadas que siguen sin resultado con el mismo `deletion_id`. El respaldo semanal conserva la recuperación de órdenes de baja sin publicación confirmada. |
| Configuración | Acordar vinculación AMQP e identidad de MS para consultar FS. El entorno de integración debe tener activos Pub/Sub, el flujo de adjuntos y la publicación de resultados de FS. La descarga conserva su ruta autenticada existente. |

El resultado durable de FS permite responder al replay sin un evento de confirmación de MS. Una cola durable y mensajes persistentes cubren reinicios que conservan el almacenamiento. Los replays cubren pérdidas de entrega o de resultado cuando el broker vuelve a estar disponible. FS conserva su respaldo de publicación de 12 horas. El tiempo observado depende de cuándo se confirma el archivo y de la disponibilidad de FS y LavinMQ.

## Fase 1 · Persistir y distribuir el nombre visible

**Estado.** Implementada y verificada localmente. La prueba punta a punta con
FS y dos réplicas de MS queda en la fase 4.

**Problema.** El nombre llega en la preparación y queda fuera de los mensajes, del historial y del ACK.

**Propuesta.** Guardarlo como metadato de la preparación. Resolver el dato al materializar el mensaje en PostgreSQL y serializar un único objeto de adjunto en todos los transportes de MS.

- [x] **B · 1.1 · Pruebas.** Cubren canal y DM, nombre Unicode, nombre inválido, preparación reintentada, ACK, evento, historial, registro sin nombre, mensaje sin adjunto y tombstone. Las pruebas de vínculo conservan el aislamiento por actor y destino.
- [x] **B · 1.2 · Regla de nombre.** La preparación recorta espacios exteriores y rechaza nombres vacíos, rutas, controles, `.`, `..` y nombres de más de 255 caracteres. MS envía a FS y registra el mismo nombre normalizado. El frame de envío aporta el ID del adjunto.
  - [x] **B · 1.2.1 · Persistencia.** La migración 011 agrega `filename` nullable a la preparación. PostgreSQL verifica que un replay compatible complete un dato anterior ausente y que un nombre distinto conserve el error de vínculo.
  - [x] **B · 1.2.2 · Lecturas.** El repositorio carga para la página los metadatos por lote con SQLAlchemy `selectin`. El claim del adjunto devuelve sus metadatos en la misma sentencia.
- [x] **B · 1.3 · DTOs y difusión.** ACK, `message.created`, historial, búsqueda y resumen usan la respuesta de adjunto con nombre opcional. Los tests de contrato pasan el payload AMQP por serialización y recepción para canal y DM. El README describe el contrato.
- [x] **NB · 1.4 · Refactor.** ACK y mensajes comparten la serialización de adjuntos. Verificación local con Ruff y pytest sobre PostgreSQL descartable.

## Fase 2 · Enviar con texto, con archivo o con ambos

**Estado.** Implementada en MS. La migración 012 mantiene el máximo de
2.000 caracteres en PostgreSQL. La aplicación y el repositorio exigen un
adjunto para el texto vacío. El vínculo se verifica en la transacción que
confirma el mensaje. Verificación local con Ruff, 561 pruebas con PostgreSQL
y LavinMQ, y 7 pruebas adicionales con Docker Compose. Pasaron todas y la
cobertura de la suite principal fue de 92,02 %.

**Problema.** Los casos de uso de envío rechazan texto vacío antes de intentar vincular el adjunto.

**Propuesta.** Validar el contenido en aplicación con la condición texto no vacío o adjunto vinculable. Reservar la aceptación definitiva al commit que guarda el vínculo exclusivo junto con el mensaje.

- [x] **B · 2.1 · Matriz de pruebas.** Las suites de canal y DM cubren texto con adjunto, texto sin adjunto, adjunto con texto vacío o de espacios, y rechazo sin ambos. PostgreSQL verifica el rollback de un vínculo ajeno y conserva las pruebas de vigencia, reutilización y reenvío.
- [x] **B · 2.2 · Validación de envío.** En canal y DM, el texto de espacios se guarda como `""` cuando se vincula un adjunto. Se conservan el límite de texto, permisos y moderación.
  - [x] **B · 2.2.1 · Transacción.** La migración 012 permite que la inserción y el reclamo del adjunto se hagan dentro de la misma transacción. El repositorio rechaza texto vacío sin ID de adjunto. Un reclamo fallido revierte el mensaje. Un reenvío por `nonce` conserva el vínculo.
- [x] **B · 2.3 · Edición.** Los autores pueden borrar el texto si el mensaje conserva su adjunto. El repositorio reclama la fila y comprueba que el mensaje siga vigente antes de escribir.
- [x] **B · 2.4 · Consumidores del texto.** Historial y resumen conservan el adjunto y exponen `content: ""`. Push usa «Archivo adjunto» como descripción genérica. Pasaron las regresiones con PostgreSQL y LavinMQ locales.
- [ ] **NB · 2.5 · Refactor.** Queda diferido compartir la regla entre envío y edición. El envío conoce el ID de adjunto antes de autorizar y la edición primero debe cargar y autorizar el mensaje existente.

## Fase 3 · Recibir y aplicar la confirmación de FS

**Estado.** Implementada y verificada localmente en MS. Pasaron 588 pruebas
con 92,00 % de cobertura. Un publicador de prueba verificó el binding real en
LavinMQ, la reentrega tras un fallo y la confirmación durable en PostgreSQL.
Pasaron los siete casos de Docker Compose de notificaciones WebSocket y push
tras separar las colas de eventos y de revocaciones por instancia.

**Integración.** El consumidor de MS se habilita mediante
`BIS_MESSAGE_ATTACHMENT_CONFIRMATION_ENABLED`. La aceptación con FS requiere
que FS publique el resultado desde su outbox. La prueba de confirmación recuperada
queda en el ítem 4.3. Los fallos de persistencia y las preparaciones ausentes
admiten una sola reentrega inmediata. La recuperación posterior requiere F4.

**Problema.** MS puede verificar el estado bajo demanda, pero el mensaje y su historial se serializan como `pending` aunque FS ya haya confirmado la generación.

**Propuesta.** Consumir el resultado de FS con una cola durable compartida por las réplicas. Persistir la confirmación por `uploadId` en la preparación y usarla en las salidas. El estado local es una proyección de FS.

- [x] **B · 3.1 · Casos de aceptación.** Cubren duplicados, confirmación anterior y posterior al vínculo en canal y DM, rollback, evento tardío tras el borrado, cierre por abandono y discrepancia de generación.
- [x] **B · 3.2 · Contrato y topología de MS.** El DTO en `adapter/messaging` valida versión, IDs, generación y fecha. `topology.py` declara el exchange directo y la cola durable compartida. `main.py` registra el consumidor al habilitar la opción. Los payloads inválidos se rechazan sin reentrega.
  - [x] **B · 3.2.1 · Resultado durable.** La migración 013 agrega generación y fecha opcionales. El caso de uso registra el resultado en el repositorio dentro de una transacción que serializa cambios sobre la preparación. Conserva el primer resultado y reconoce cierres y borrados. Si falta la preparación, la entrega admite un reintento inmediato.
  - [x] **B · 3.2.2 · ACK.** El consumidor confirma después del commit o de una decisión idempotente. Las pruebas cubren NACK tras un fallo y reentrega con el broker real. Los logs identifican el evento sin incluir URLs firmadas.
- [x] **B · 3.3 · Proyección pública.** ACK, eventos de mensajería e historial muestran `confirmed` cuando la confirmación se conoce y `pending` en los demás casos. Los eventos internos anteriores siguen siendo compatibles. `attachment.check` y la autorización de descarga conservan sus verificaciones independientes.
- [ ] **NB · 3.4 · Aviso WebSocket en vivo.** Diferido. El historial ya expone el estado confirmado y la consulta bajo demanda sigue disponible. Para actualizar una vista abierta sin recargar, acordar audiencia y deduplicación con el frontend antes de introducir un evento.

## Fase 4 · Pedir replay de confirmaciones y bajas pendientes

**Estado.** Implementada y verificada localmente en MS con PostgreSQL y LavinMQ.
Pasaron 594 pruebas, con 91,31 % de cobertura. El contrato de replay se probó
con respuestas simuladas de FS. La aceptación entre ambos servicios sigue
pendiente del publicador y del receptor reales de FS.

**Problema.** Una caída o pérdida de entrega puede dejar una confirmación pendiente en MS. Para las bajas, LavinMQ puede aceptar un comando que FS todavía no procesó, o puede perderse el resultado de FS.

**Propuesta.** Un barrido compartido de 12 horas selecciona los dos tipos de replay. La recuperación semanal atiende las órdenes de baja que todavía carecen de confirmación de publicación.

- [x] **B · 4.1 · Pruebas de fallos.** Las pruebas de MS cubren avisos pendientes, bajas sin resultado, confirmación concurrente al reclamo, dos réplicas, timeout y publicación sin confirm. El pendiente conserva su elegibilidad y el resultado recibido se aplica de forma idempotente.
- [x] **B · 4.2 · Selección acotada.** La migración 014 persiste la ventana compartida y crea índices de pendientes. Cada tipo reclama tandas de hasta 20 con token y lease, y procesa sucesivas tandas con el corte fijo de la ventana. Se excluyen mensajes borrados y bajas con resultado terminal. Los fallos quedan para la próxima ventana.
  - [x] **B · 4.2.1 · Validación.** Publicación fuera de la transacción en el exchange de solicitudes. La confirmación conserva la identidad original y el cierre terminal se persiste antes del ACK. Sin resultado, la validación puede volver a pedirse.
  - [x] **B · 4.2.2 · Baja.** El barrido de 12 horas reenvía bajas con confirm de publicación y sin resultado de FS, usando el mismo `deletion_id`. Con replay habilitado, el barrido semanal y el despacho inmediato buscan obligaciones sin confirm de publicación.
  - [x] **B · 4.2.3 · Observabilidad.** Las pruebas cubren lease vencido y resguardo por token. Los logs de cada grupo muestran cantidad y antigüedad de la tanda. La confirmación AMQP y el resultado de FS se conservan por separado.
- [ ] **B · 4.3 · Aceptación.** Probar con dos cuentas en canal y DM el mensaje solo con archivo, publicación pendiente, confirmación normal y confirmación recuperada por replay. Luego borrar y comprobar que un comando reenviado conserva su ID y recibe el resultado.
- [ ] **NB · 4.4 · Refactor.** Se reutiliza el reclamo de bajas. Las ventanas semanal y de 12 horas conservan su coordinación separada. Diferido unificar sus relojes.

## Fase 5 · Retirar el PUT previo al borrado de canal

**Estado.** Implementada y verificada localmente en MS. Pasaron 596 pruebas
con 91,61 % de cobertura y los siete casos de Docker Compose. Una prueba con
PostgreSQL y LavinMQ comprobó el despacho inmediato desde el borrado. El corte
coordinado en el entorno desplegado sigue pendiente.

**Problema.** Una revocación previa en FS puede bloquear una descarga mientras el mensaje sigue vigente en MS.

**Propuesta.** El commit del borrado lógico en MS define la vigencia del vínculo. FS consulta a MS cada vez que emite una URL. Se acepta que una descarga que ya obtuvo autorización antes del commit pueda terminar. Las URLs emitidas conservan su vencimiento.

- [x] **B · 5.1 · Pruebas.** El borrado de canal funciona sin cliente HTTP de FS. PostgreSQL acredita que el vínculo sigue autorizado durante la transacción y tras el rollback. Después del commit, la consulta interna devuelve `404` y la obligación de baja queda registrada. Repetir el borrado conserva el resultado sin volver a despertar el despacho.
- [x] **B · 5.2 · Retirar la llamada.** Se eliminaron el PUT previo, el puerto de revocación y su requisito de configuración. La autenticación permanece para la preparación y consulta bajo demanda de MS a FS y para la consulta de vínculo de FS a MS.
- [ ] **B · 5.3 · Corte coordinado.** Desplegar MS sin la llamada antes de que FS retire su endpoint. Verificar el commit de borrado, la publicación inmediata por LavinMQ y los caminos de recuperación.
- [x] **NB · 5.4 · Refactor.** Se reemplazó el doble de revocaciones por una verificación del disparo posterior al borrado lógico.
