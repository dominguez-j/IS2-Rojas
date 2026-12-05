# JIRA-369 · Carga de archivos en mensajes

Plan de implementación para FS, Messaging Service (MS), Servers Service (SS),
Gateway y el cliente. La [ADR 0007](../adr/0007-message-file-download-authorization.md)
registra el diseño acordado de descarga. Los checkboxes reflejan trabajo verificado.

El [ADR de despacho asíncrono](../adr/0009-async-work-dispatch.md) puede avanzar en
paralelo. La verificación del despliegue base, la firma de cargas y la confirmación
de generación desde Pub/Sub pueden continuar con la arquitectura vigente. Al
diseñar una tarea diferida nueva, como la limpieza de intentos, aplicar las
garantías de admisión, despacho y recuperación de ese ADR.

## Cómo avanzar y retomar

Cada tarea tiene un ID y una clasificación. Marcá `[x]` cuando la tarea esté
verificada. El estado de la fase se deriva de sus checkboxes:

| Estado | Condición | Paso siguiente |
| --- | --- | --- |
| **Bloqueante** | Queda al menos una tarea **B** sin marcar | Resolver las dependencias de la fase siguiente antes de avanzar |
| **Laxa** | Todas las B están marcadas y queda alguna **L** | Avanzar y conservar los pendientes en esta fase |
| **Completada** | Todas las tareas están marcadas | Continuar con la fase siguiente |

La comprobación del despliegue oficial (1.3 y 2.4) queda pendiente hasta disponer
del entorno. El desarrollo local puede continuar con pruebas unitarias, de
integración y de extremo a extremo en un entorno aislado. Las pruebas locales
documentan el comportamiento ejercitado. La aceptación en staging sigue en 8.3.

En cada fase, cerrar primero las decisiones que condicionan la prueba. Ejecutar
**test → mínima implementación → refactor** por cada grupo de comportamiento.
Observar el fallo esperado antes de implementar, hacer pasar la prueba y volver a
correrla después del refactor. En la fase 1, verificar el despliegue real y
agregar una prueba de regresión solo si el despliegue revela un fallo. Los ítems
de cada grupo se pueden alternar de a uno para
evitar escribir todas las pruebas de la fase antes de producir el primer cambio.

Al cerrar una iteración, actualizar el estado de la fase y anotar junto al último
ítem trabajado el comando o evidencia, y el impedimento concreto si quedó abierto.
En FS usar Maven Wrapper, suites relacionadas, Spotless y la cobertura exigida
por el repo. Para cambios documentales, revisar enlaces y `git diff --check`.

## Fase 1 · Ejecutar FS como servicio de Cloud Run

**Estado actual:** despliegue oficial pendiente de verificación.

**Problema.** La worker pool consume trabajo en segundo plano y carece de URL HTTP.

**Solución.** Reutilizar Spring MVC, `PORT` y las probes en un servicio autenticado
que mantenga el procesamiento aun sin tráfico HTTP. El servicio se desplegó
con la imagen y la configuración de la worker pool, que queda en cero
instancias. La activación de adjuntos se verifica en la fase 8.

- [x] **B · 1.1 · Implementación en el repositorio.** Retirar el workflow de autopublicación de GitHub Actions y el traspaso de la imagen al job de despliegue. GitHub Actions ejecuta lint, compilación, tests, build Docker y SAST.
- [x] **B · 1.2 · Configuración de Cloud Run.** `bucket-and-image-processor` está en `us-central1`, con una instancia mínima y facturación basada en instancias. La worker pool está en cero. El trigger global de Cloud Build está habilitado para `^main$` y usa el `Dockerfile` de la raíz. El [PR #14](https://github.com/Discord-Orbs/bucket-and-images-processor/pull/14) retiró el despliegue anterior de GitHub Actions.
- [ ] **B · 1.3 · Verificación del despliegue.** Seguir el [procedimiento de verificación](../detailed/CLOUD_RUN_DEPLOYMENT.md#verificar-procesamiento-y-backlog). Si aparece un fallo, cubrirlo con una prueba de regresión antes de corregirlo.
  - [x] **HTTP del servicio base.** Cloud Run marcó la revisión `bucket-and-image-processor-00001-csq` como lista. `/livez` y `/readyz` respondieron `200` con autenticación y `/livez` respondió `403` sin ella.
  - [x] **Despliegue desde `main`.** Cloud Build (`b4bb89ea-3f45-4302-810d-7af477f66a69`, commit `fd70f212`) terminó en `SUCCESS`. La revisión `bucket-and-image-processor-00003-xrd` quedó lista, recibió el 100 % del tráfico y registró `pubsub.subscriber.started`.
  - [ ] **Sondas y procesamiento.** Repetir las sondas sobre la revisión desplegada y confirmar con recursos aislados que Pub/Sub y AMQP procesan sin tráfico HTTP. Registrar resultados y evolución del backlog. El evento `pubsub.subscriber.started` acredita el inicio del suscriptor.
- [x] **B · 1.4 · Documentación.** El [procedimiento operativo](../detailed/CLOUD_RUN_DEPLOYMENT.md) describe cómo verificar el backlog y cómo volver a la worker pool. La evidencia de la prueba queda en 1.3.

## Fase 2 · Reservar y firmar cargas en FS

**Estado actual:** reserva y firma implementadas. Verificación oficial pendiente.

**Problema.** El cliente necesita un ID estable y una URL que permita crear solo
el objeto reservado dentro del límite de tamaño.

**Solución.** FS reserva en PostgreSQL y devuelve `upload_id`, URL V4 de `PUT`,
cabeceras y vencimiento. GCS recibe los bytes directamente.

La comprobación operativa de F1 y la prueba de firma contra GCS real siguen
pendientes. Pueden realizarse junto con la aceptación en staging.

- [x] **B · 2.1 · Contrato.** Acordados el [HTTP interno de reserva](../../contracts/MESSAGE_UPLOAD_RESERVATION.md), el ID token de Google, el username canónico, **30.000.000 bytes** y **7 minutos**. La excepción async-first está en el [ADR 0008](../adr/0008-message-upload-reservation.md) y la transición de identidad en el [plan para Azure](MESSAGE_UPLOAD_AUTH_AZURE.md).
- [x] **B · 2.2 · Test de reserva.** `MessageUploadReservationTest` verifica con PostgreSQL la concurrencia, los conflictos, el aislamiento por actor, una clave nueva después del vencimiento y la recuperación del mismo intento tras un fallo del firmante.
- [x] **B · 2.3 · Implementación mínima de reserva.** V10 persiste UUID, actor, destino, nombre visible, clave y vencimiento. Las claves son `server-files/<server_id>/<upload_id>` o `dm-files/<upload_id>`. La firma usará el bucket privado `message-files`. El nombre visible se guarda por separado.
- [ ] **B · 2.4 · Test de firma y GCS.** Probar invocador no autorizado, CORS, máximo exacto, máximo más un byte, cabeceras ausentes o alteradas, URL vencida y sobrescritura. Verificar con GCS real en staging.
- [x] **B · 2.5 · Implementación mínima de firma.** FS expone el HTTP interno y emite `PUT` V4 con `x-goog-if-generation-match: 0` y `x-goog-content-length-range: 1,30000000`, mediante firma IAM. La prueba en GCS real queda en 2.4.
- [ ] **L · 2.6 · Refactor.** Reutilizar el cliente GCS y las convenciones de configuración de FS donde preserven las garantías. Repetir las pruebas de reserva y firma.

## Fase 3 · Confirmar la generación desde Pub/Sub

**Estado actual:** completada en el repositorio. La prueba con GCS y Pub/Sub
reales se verifica en staging durante la aceptación de la fase 8.

**Problema.** Una reserva puede quedar vacía y la notificación de GCS puede llegar
tarde o repetida.

**Solución.** Una suscripción pull dedicada entrega `OBJECT_FINALIZE` de
`message-files`. FS confirma la generación en PostgreSQL.

- [x] **B · 3.1 · Test.** Las pruebas del receptor y de PostgreSQL cubren bucket y clave, duplicados concurrentes, generación conflictiva, evento ajeno, aviso tardío válido, intento terminal y fallo antes del ACK.
- [x] **B · 3.2 · Implementación mínima.** V11 conserva la generación y su tamaño junto con la reserva. El receptor hace ACK tras commit y NACK ante fallas técnicas. Un objeto ajeno o conflictivo conserva el estado previo. FS guarda la confirmación para consulta posterior.
- [x] **B · 3.3 · Documentación.** El [contrato de entrada](../../contracts/MESSAGE_UPLOAD_FINALIZATION.md) especifica metadatos, idempotencia y ACK. La [guía de Pub/Sub](../detailed/GOOGLE_EVENTS.md#finalización-de-adjuntos-de-mensajes) describe el topic, la suscripción y los permisos.
- [x] **L · 3.4 · Refactor.** Ambos consumidores usan el mismo parser de metadatos, fábrica y ciclo de vida. Verificación local con Maven Wrapper (`verify spotless:check`) y validación de AsyncAPI.

## Fase 4 · Preparar el adjunto por WS y vincularlo al mensaje

**Estado actual:** backend implementado y verificado localmente. La integración
con el cliente y la aceptación del flujo completo se verifican en la fase 8.

**Problema.** Una carga exitosa todavía puede carecer de un mensaje publicado.
Los reenvíos tampoco deben permitir usar el mismo adjunto en otro mensaje.

**Solución.** MS prepara el adjunto, el cliente hace `PUT` y MS persiste un
vínculo exclusivo en la misma transacción que el mensaje.

El mensaje se publica de inmediato y el adjunto se representa como pendiente
mientras FS confirma la generación. La confirmación de FS es necesaria para
habilitar la descarga.

- [x] **B · 4.1 · Contrato.** Los [frames de adjuntos](../../contracts/MESSAGE_ATTACHMENT_MESSAGING.md) definen correlación por `requestId`, errores, publicación inmediata y consulta bajo demanda del estado.
- [x] **B · 4.2 · Test de preparación.** Las pruebas locales cubren canal y DM, actor de sesión, reenvío, permiso revocado y timeout de FS. La preparación de canal usa el cliente directo de permisos.
- [x] **B · 4.3 · Implementación mínima de preparación.** MS admite `attachment.prepare`, aplica las reglas del canal o del DM, llama a FS y devuelve URL, cabeceras, ID y vencimiento en `attachment.prepared`. La asociación al mensaje se sigue en 4.5.
- [x] **B · 4.4 · Test de asociación.** PostgreSQL verifica exclusividad concurrente, reenvío y rollback por actor o destino incorrecto. WebSockets locales verifican el estado pendiente del mensaje recibido. Las pruebas de estado ejercitan la comprobación de una carga propia o vinculada y sus permisos. El PUT y su posible `412` reales quedan para staging.
- [x] **B · 4.5 · Implementación mínima de asociación.** MS vuelve a autorizar el envío y confirma mensaje y vínculo exclusivo en una transacción. El cliente puede consultar un `412` ambiguo con `attachment.check`. FS devuelve el estado actual sin emitir una firma de lectura.
- [x] **L · 4.6 · Refactor.** Se reutilizaron envío, historial, idempotencia y autenticación. Verificación de FS con `verify spotless:check` y de MS con Ruff y pytest, incluido PostgreSQL descartable y dos WebSockets locales.

## Fase 5 · Descargar adjuntos de canal

**Estado actual:** backend y ruta de Gateway implementados. La integración
en el despliegue oficial se verifica en la fase 8.

**Problema.** FS debe comprobar que el adjunto pertenece a un mensaje visible y
que el usuario aún tiene permiso sobre el canal.

**Solución.** El cliente pide la descarga por `upload_id` vía Gateway. FS consulta
por HTTP el vínculo vigente a MS y el permiso de lectura a SS. Firma la generación
confirmada si el vínculo y el permiso siguen vigentes y la descarga está habilitada.
Las consultas posteriores al commit del borrado lógico reciben `404` de MS.

- [x] **B · 5.1 · Contrato.** La [descarga de canal](../../contracts/MESSAGE_ATTACHMENT_DOWNLOAD.md) especifica ruta, identidades, controles y la vigencia de cinco minutos.
- [x] **B · 5.2 · Test del vínculo.** Verificar lectura del vínculo de canal activo, cambio al borrar y un borrado concurrente con la firma.
- [x] **B · 5.3 · Implementación del vínculo.** Consultar directamente a MS en cada solicitud de firma.
- [ ] **B · 5.4 · Verificación de autorización y firma.** Ejercitar el flujo completo con las identidades, el Gateway y GCS del entorno de staging.
- [x] **B · 5.5 · Implementación de descarga.** Verificar autoridad y vínculo, firmar el `GET` para la generación exacta y forzar descarga como adjunto. El endpoint habilitado por el Gateway usa la identidad de Cloud Run.
- [x] **L · 5.6 · Refactor.** Reutilizar el firmante IAM de FS y aislar la autorización de canal antes de incorporar el flujo de DM.

## Fase 6 · Descargar adjuntos de DM con autorización de MS

**Estado actual:** backend implementado y verificado localmente. La aceptación
con Cloud Run y GCS se realiza en la fase 8.

**Problema.** MS posee la conversación y el mensaje de DM. FS necesita confirmar
ambos hechos para firmar.

**Solución.** Para cada solicitud de firma, FS pide por HTTP una decisión
conjunta a MS para el usuario, la conversación y el `upload_id`. MS comprueba
el estado confirmado y devuelve `message_id` cuando autoriza. Cada consulta
posterior al commit del borrado o retiro del vínculo lo ve de inmediato,
sin esperar un evento. Ante un fallo de MS, devolver `503`.

La consulta directa queda como estrategia de esta versión. El caché como
autoridad local con invalidación por eventos se evaluará si el tráfico medido
empieza a afectar a MS, según el [ADR 0007](../adr/0007-message-file-download-authorization.md).

- [x] **B · 6.1 · Contrato.** La [descarga de DM](../../contracts/MESSAGE_ATTACHMENT_DOWNLOAD.md#mensaje-directo) define la llamada interna, la credencial de FS y las respuestas. MS comprueba permiso de lectura y vínculo vigente en una sola consulta de base.
- [x] **B · 6.2 · Test.** La consulta HTTP de Messaging con PostgreSQL cubre a ambos participantes, terceros, DM incorrecto, adjunto sin publicar, vínculo retirado y denegación tras el commit del borrado. Las pruebas de FS verifican que cada intento consulta a MS, que se exige una generación confirmada y que una falla de MS impide firmar.
- [x] **B · 6.3 · Implementación mínima.** FS consulta a MS por HTTP en cada solicitud de DM y reutiliza la firma por generación. Las decisiones de autorización se resuelven por solicitud.
- [x] **L · 6.4 · Refactor.** Canal y DM comparten el caso de uso de firma y mantienen sus comprobaciones separadas. Las pruebas de `MessageUploadReservationTest` cubren ambos destinos.

## Fase 8 · Limpiar intentos y activar de punta a punta

**Estado actual:** Messaging aplica el plazo a nuevas preparaciones y decide
el cierre por LavinMQ. FS admite, despacha y procesa la limpieza hasta el
borrado por generación. Quedan la aceptación y la activación en staging.

**Problema.** Una carga puede llegar a GCS sin quedar vinculada a un mensaje.
El vencimiento de la URL de carga, por sí solo, no identifica un archivo
abandonado: la publicación del mensaje y la confirmación de Pub/Sub pueden
llegar después. Messaging conoce el vínculo y FS conoce la generación.

**Estrategia.** Dar 24 horas desde el vencimiento de la URL firmada para
vincular el adjunto. La limpieza se limita a intentos que nunca se vincularon.
Un mensaje borrado conserva el antecedente de vinculación y su archivo queda
fuera de esta tarea. El reloj de PostgreSQL en Messaging decide si un nuevo
envío entra en el plazo, dentro de la misma transacción que guarda el mensaje
y reclama el adjunto. Repetir un envío ya confirmado recupera el mismo mensaje.

**Solución prevista.** Coordinar el cierre por comandos y eventos, según los
[límites entre servicios](../adr/0002-service-boundaries.md) y el
[despacho asíncrono](../adr/0009-async-work-dispatch.md). FS registra la fecha
de elegibilidad con la reserva y despacha una señal diferida por LavinMQ. Al
recibirla, vuelve a comprobar el plazo persistido. Cada 12 horas, un barrido
indexado recupera señales pendientes y tareas vencidas que siguen sin avanzar,
incluida una señal confirmada por el broker cuya entrega se haya perdido.
El barrido se limita a publicar o republicar en LavinMQ, con la misma identidad
del trabajo y respetando las reservas vigentes y el próximo intento elegible.
El consumidor ejecuta la limpieza y el borrado físico. Si LavinMQ no está
disponible, la tarea permanece en PostgreSQL hasta recuperar el despacho.
Verificar en staging
que la versión de LavinMQ admita la [entrega diferida](https://lavinmq.com/documentation/delayed-message).

Messaging confirma de forma durable que el intento quedó cerrado para nuevos
vínculos. El [contrato de cierre](../../contracts/MESSAGE_ATTACHMENT_CLEANUP.md)
detalla el comando, los resultados y el ACK.
La confirmación debe coordinarse en la misma fila que reclama la publicación,
incluidos los intentos cuya preparación no llegó a registrarse. FS puede
cerrar la reserva y admitir la baja tras recibir esa decisión. Borrar solo una
generación comprobada para el bucket y la clave de la reserva, con precondición
de generación. Si la confirmación del objeto llega después del cierre, debe
poder activar la limpieza de esa generación sin reabrir la reserva.

**Consecuencias.** El usuario tiene un plazo explícito para publicar después de
vencer el permiso de carga. Los intentos antiguos cuyo plazo se desconoce se
conservan hasta recuperar su vencimiento de una fuente autorizada. La limpieza
física puede demorarse por el despacho y los reintentos. El estado durable
permite reanudar sin repetir efectos y limita las consultas a trabajo elegible.
La activación requiere verificar permisos, recuperación y continuidad operativa.

- [x] **B · 8.1 · Política y test de limpieza.** Ventana de 24 horas desde el vencimiento de la URL. Las pruebas de Messaging cubren el plazo y el vínculo permanente. FS prueba autorización de cierre, protección de `LINKED`, observación de generaciones sin confirmación, duplicados, confirmación tardía, reintentos y precondición de generación.
- [x] **B · 8.2 · Implementación mínima de limpieza.** Admitir trabajo duradero con entrega diferida por LavinMQ y respaldo cada 12 horas. Coordinar el estado terminal con el vínculo y borrar por generación. Registrar `upload_id`, operación y causa en JSON, sin URLs firmadas, nombres de archivo ni tokens.
  - [x] Admisión atómica y publicación diferida. El respaldo reclama intenciones por fecha, excluye publicaciones con reserva vigente y vuelve a usar el mismo `upload_id` aunque LavinMQ haya confirmado una señal que no avanzó.
  - [x] Consumir la señal y la decisión de cierre. Registrar el progreso durable para detener la republicación tras la resolución y borrar las generaciones comprobadas.
- [ ] **B · 8.3 · Aceptación en staging.** Verificar carga y descarga de canal y DM con dos cuentas, denegación a terceros, denegación de nuevas solicitudes después del borrado, expiraciones y consumidor FS sin tráfico HTTP. Pasar las suites de regresión de los flujos existentes.
- [ ] **B · 8.4 · Activación y documentación.** Habilitar adjuntos en el servicio de Cloud Run. Confirmar backlog, bajas, publicación y rollback. Actualizar documentación vigente y contratos publicados al habilitar la función.
- [ ] **L · 8.5 · Refactor.** Reducir duplicación de fixtures y pasos de verificación. Repetir la aceptación afectada y registrar los resultados.

## Fase 9 · Baja física de adjuntos de mensajes borrados

**Estado actual:** baja implementada y verificada localmente en FS y Messaging.
F8 protege las cargas que algún mensaje consumió. F9 permite borrarlas cuando
Messaging confirma el borrado de un mensaje de canal o DM. Falta aceptación
en staging.

### Admisión y resultado

1. Messaging confirma el borrado lógico y guarda la obligación de borrar el
   adjunto y el comando en su outbox, en la misma transacción. Responde al
   cliente tras el commit según el contrato vigente. Los avisos WebSocket
   `message.deleted` y `dm.message.deleted` conservan su función de notificación.
2. Después del commit, Messaging publica el comando persistente en un exchange
   `direct` con una cola durable de FS. Conserva un `deletion_id` estable y la
   referencia al `upload_id` y `message_id`. Registra el confirm del broker y
   exige `mandatory` sin retorno. Una confirmación de publicación deja la
   obligación abierta hasta el resultado de FS.
3. FS autentica al productor mediante los permisos del broker, valida la
   identidad del adjunto y registra inbox y tarea antes del ACK de entrada.
   Ejecuta con token y reserva fuera de la transacción. Resuelve bucket, clave y
   generación desde su reserva o la consulta exacta a GCS cuando corresponda.
   Conserva el cierre frente a una finalización tardía. El comando de Messaging
   autoriza la baja de un adjunto ya vinculado y tiene una admisión propia.
4. FS guarda el desenlace y su outbox antes de confirmar la ejecución. Al
   repetir el comando con el mismo `deletion_id`, recupera la tarea abierta o
   vuelve a emitir el resultado durable. Messaging deduplica el resultado y
   cierra la obligación de éxito en la misma transacción que registra el inbox.
   Un fallo terminal queda visible con alerta y vía de reactivación explícita.

La autorización de nuevas URLs sigue el contrato vigente de canal y DM.
La notificación al cliente tampoco depende de que GCS termine la baja. El
resultado exitoso de FS acredita la resolución de las generaciones objeto de
la tarea. El espacio recuperable depende además de la retención y *soft delete*
del bucket. Ver [Soft delete en GCS](https://docs.cloud.google.com/storage/docs/soft-delete).

### Recuperación de bajas abiertas

El confirm de LavinMQ acredita admisión por el broker. El ACK de entrada de
FS acredita que la tarea se guardó en su base. El resultado de éxito acredita
el desenlace de la baja. Para recuperar una publicación perdida entre commit y
envío, el respaldo también debe buscar comandos con outbox pendiente.

Messaging ejecuta un único barrido automatizado e indexado una vez por semana,
independiente de LavinMQ. Reclama una ventana por vez, consulta su PostgreSQL
por bajas pendientes de publicación o resultado y republica el mismo
`deletion_id`. Respeta
`next_attempt_at` y las reservas vigentes. FS ejecuta y reintenta los efectos
en GCS. Una respuesta terminal ya registrada excluye la baja del barrido.
El comando de baja se publica inmediatamente después del commit por LavinMQ.

| Incidente | Recuperación |
| --- | --- |
| Messaging cae después del commit y antes de publicar | El próximo barrido publica el outbox pendiente, aunque LavinMQ haya estado sano durante todo el intervalo. |
| FS se desconecta antes del ACK y LavinMQ conserva la cola | El broker reentrega. La admisión durable deduplica si FS había alcanzado a confirmar. |
| Se pierde el comando después del confirm, o el resultado nunca llega a Messaging | El barrido vuelve a publicar la obligación pendiente. FS recupera el trabajo o reemite el resultado registrado. |
| LavinMQ está inaccesible | Las bases conservan el trabajo. Se puede recuperar el despacho cuando el broker y las rutas vuelvan a estar disponibles. |
| LavinMQ pierde su almacenamiento | Tras recuperar la topología, el proceso semanal puede republicar el mismo comando desde el estado de Messaging. |

El calendario semanal tolera que una publicación o respuesta perdida espere al
siguiente barrido. La recuperación depende de que el proceso y sus dependencias
vuelvan a estar disponibles. No se programan mensajes diferidos en LavinMQ para
consultar el estado de Messaging.

### Verificación e implementación

- [x] **B · 9.1 · Contrato.** El [contrato de baja](../../contracts/LINKED_ATTACHMENT_DELETION.md)
  define mensajes, identidades y resultado terminal para canal y DM. El alcance
  cubre nuevos borrados individuales confirmados en Messaging.
- [x] **B · 9.2 · Admisión y despacho en Messaging.** Guardar borrado y outbox
  juntos, publicar de inmediato y recuperar con un barrido semanal indexado.
  Las pruebas cubren concurrencia, ventana compartida y repetición con el mismo
  ID. LavinMQ local verificó la publicación y recepción después de omitir el
  primer resultado. El barrido emite `attachment_deletion_weekly_pending` en
  nivel WARN por cada baja reclamada antes de republicar.
- [x] **B · 9.3 · Consumo y baja en FS.** Guardar la decisión durable y usar el
  ejecutor por generación. Las pruebas cubren una identidad inconsistente y
  la reproducción del resultado sin repetir el borrado físico.
- [ ] **B · 9.4 · Confirmación y aceptación.** Probar caída después del borrado
  físico, pérdida del resultado, replay del resultado existente, indisponibilidad
  de LavinMQ y recuperación. En staging verificar que el objeto deja de estar
  disponible y revisar el espacio retenido por la política del bucket.

Cualquier carga inicial de bajas anteriores a F9 y el borrado masivo de
canales precisan su propio alcance. La reconciliación semanal trabaja sobre
obligaciones ya registradas.

## Referencias

[Facturación de Cloud Run](https://docs.cloud.google.com/run/docs/configuring/billing-settings) ·
[Autenticación entre servicios](https://docs.cloud.google.com/run/docs/authenticating/service-to-service) ·
[Cabeceras de GCS](https://docs.cloud.google.com/storage/docs/xml-api/reference-headers) ·
[Firma V4](https://docs.cloud.google.com/storage/docs/access-control/signing-urls-with-helpers) ·
[Notificaciones GCS](https://docs.cloud.google.com/storage/docs/pubsub-notifications)
