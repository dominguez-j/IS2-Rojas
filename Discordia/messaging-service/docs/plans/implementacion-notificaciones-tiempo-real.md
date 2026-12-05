# Plan de implementación de notificaciones en tiempo real

**Estado:** contrato y módulos de notificaciones implementados. El consumo de origen y la
selección de grupos se registran al arrancar. Los avisos tienen un TTL de 30 segundos.
El límite de acumulación queda diferido por decisión del equipo.

**Referencias:** [ADR-015](../adr/ADR-015_Notificaciones_Tiempo_Real.md),
[topología y migraciones](../realtime-notifications.md) y
[contrato AsyncAPI](../asyncapi/realtime-notifications.yaml).

Marcar una casilla cuando el cambio y su verificación estén completos. Si una decisión cambia,
actualizar el ADR o el contrato correspondiente junto con este plan. Registrar la evidencia de
cada hito en el PR o debajo de su criterio de cierre.

## Alcance y orden

Entregar primero un recorrido completo de miniatura actualizada: User Service confirma el cambio,
publica `users.profile.thumbnail-updated.v1`, una réplica de Messaging ejecuta el manejador y el
cliente destinatario recibe `thumbnail-refresh` para recargar solo la miniatura. Completar
las audiencias de canal y servidor con pruebas de aislamiento. Los pasos específicos de servidor
pueden avanzar en paralelo y no bloquean el despliegue del aviso por usuario. Activar cada
aviso por separado.

El flujo es best-effort. La recuperación consiste en volver a consultar el recurso. La
autorización del contenido y la purga durable de canales tienen sus propios flujos.

Las tareas de observabilidad y ensayo de rollback quedan diferidas. Para la prueba inicial
se mantiene el registro de descartes previsto por el contrato.

El aviso directo al dueño se publica al procesar el evento de origen. Para
la distribución por servidor, Messaging solicita por LavinMQ a Server Service los
servidores a los que pertenece ese usuario. Esta consulta es independiente del aviso
directo. Al recibir la respuesta, Messaging publicará por `server.<id>` para los sockets
autorizados e interesados en cada servidor. Para este flujo, la distribución a terceros
se limita a esa audiencia. El frontend puede agrupar avisos duplicados si el dueño
también recibe uno por servidor. La consulta y la respuesta están definidas en
[el contrato de membresías](../asyncapi/server-membership.md).

## 1. Cerrar el contrato de la primera entrega

- [x] Identificar el punto de integración en User Service. `AvatarThumbnailListener` entrega
  el resultado a `ProcessAvatarThumbnailCommandHandlerImpl`, que persiste la miniatura y el
  registro de procesamiento en una transacción. Publicar después del commit, únicamente
  para un resultado nuevo que se pueda servir como miniatura vigente. El lector
  `GetAvatarThumbnailQueryHandlerImpl` requiere el upload vigente y una miniatura servible.
  Un resultado fallido, invalidado o duplicado no genera aviso. Si la miniatura se registra
  antes de que el original se apruebe, la transición que la haga consultable tendrá que
  emitir el aviso para cubrir ese orden de llegada.
- [x] Confirmar la audiencia inicial: el propio usuario en todos sus sockets autenticados.
  La primera entrega no solicita destinatarios a Server Service ni a User Service.
- [x] Fijar en AsyncAPI tres contratos separados: evento AMQP de origen, aviso AMQP de audiencia
  y frame WebSocket. Usar `eventId` como identificador de diagnóstico y correlación. Definir para
  cada payload los campos obligatorios, restricciones y ejemplos válidos.
- [x] Especificar los identificadores de la ruta: `users.events` (`topic`, nombre configurable
  en ambos servicios),
  `messaging.realtime.users.profile` (cola compartida) y `users.profile.*.v1` (enlace).
  Registrar la lista de tipos permitidos para ese grupo. El payload usa `source: users`,
  `type: thumbnail-updated` y `version: 1`.
- [x] Definir la publicación como unidireccional. User Service invoca su publicador LavinMQ,
  con el exchange por configuración y una clase que construye la clave
  `users.profile.thumbnail-updated.v1`. Messaging no envía respuesta.

**Cierre:** están identificados el punto de publicación, los destinatarios y los contratos de
los tres saltos. Una réplica antigua puede seguir atendiendo el protocolo actual durante el
despliegue, con los avisos nuevos desactivados.

## 2. Separar los módulos de notificaciones

| Responsabilidad | Ubicación y diseño propuesto |
|---|---|
| Tipos de audiencia, aviso y comando | `application/model/notification.py` y `application/service/notifications/`. Tipos explícitos para usuario, canal y servidor. El comando recibe un evento validado y devuelve cero o más avisos con destino y frame tipados. |
| Contratos y catálogo de origen | `adapter/messaging/notification_contracts.py` y `adapter/messaging/notification_registry.py`. Registro explícito por `(origen, grupo, tipo, versión)` que vincula el modelo Pydantic con el comando. El catálogo agrupa registros por cola y versión. |
| Consumo de origen | `adapter/inbound/messaging/notification_consumer.py`. Implementa el flujo común de recepción, validación, despacho, publicación y confirmación. |
| Publicación por audiencia | Puerto `AudiencePublisher` en `application/port/outbound/audience_publisher.py` y adaptador `RabbitAudiencePublisher` en `adapter/outbound/messaging/audience_publisher.py`. |
| Recepción y entrega local | Extender `adapter/inbound/messaging/consumer.py` para reconocer el aviso interno en la cola exclusiva. Delegar la selección de sockets al registro de conexiones. |

- [x] Definir el comando del manejador mediante un `Protocol` con `execute(event)`. Usar un
  método común en el consumidor como flujo fijo y delegar solo la transformación al comando.
  Inyectar puertos cuando un manejador necesite consultar a otro servicio. Evitar una clase
  base por evento y el registro automático mediante efectos al importar módulos.
- [x] Preparar la construcción del catálogo. Rechazar registros duplicados, claves mal formadas y grupos
  sin definición de cola. Verificar que cada versión habilitada tenga un enlace y que una
  publicación admitida coincida con una sola cola de entrada de avisos.
- [x] Mantener los casos de uso de mensajes sobre sus puertos actuales. Reutilizar los
  constructores de claves y la cola exclusiva. Separar los avisos nuevos de los modelos de
  mensajes persistidos y de sus reglas de publicación.

**Cierre:** un segundo evento del mismo grupo se puede registrar con su modelo, comando y
pruebas sin modificar el flujo común.

## 3. Implementar la entrada AMQP y segmentar el consumo

- [x] Agregar `SEGMENTED_EVENT_HANDLING` y `EVENT_HANDLING_GROUPS` a `Settings` y documentar
  ejemplos en `.env.example`. Por defecto consumir todos los grupos registrados. En modo
  segmentado exigir la lista JSON, aceptar `[]` y rechazar grupos desconocidos. Resolver y
  validar la selección contra el catálogo antes de iniciar el broker.
- [x] Construir el catálogo al arrancar. Declarar una cola nombrada por `origen.grupo`,
  compartida entre réplicas. Enlazar por las
  versiones admitidas y registrar únicamente los consumidores de los grupos seleccionados.
  Retirar un consumidor sin borrar la cola ni sus enlaces. Usar el orden de arranque y
  apagado del `lifespan` en `main.py`. Mantener la suscripción de purga y la cola exclusiva
  de audiencia fuera del filtro.
- [x] Declarar las colas de avisos con un TTL de mensajes de 30 segundos en todas las réplicas.
- [ ] **Diferido.** Elegir un máximo de mensajes o bytes por cola y la política de descarte
  al alcanzarlo. TTL 30 segundos limita antigüedad; prefetch 4 limita entregas sin confirmar
  por consumidor. Ninguno establece un máximo explícito de mensajes o bytes almacenados.
- [x] Implementar este flujo por entrega:
  1. Leer el cuerpo y la clave de publicación. Resolver la entrada del catálogo con el
     contexto del consumidor y la clave.
  2. Validar el cuerpo con el modelo registrado. Comprobar que origen, tipo y versión del
     cuerpo coincidan con la ruta. El grupo se toma de la clave y del catálogo.
  3. Ejecutar el comando y publicar los avisos resultantes. Consolidar destinos repetidos
     para el mismo aviso. Registrar resultados parciales si falla un destino.
  4. Confirmar la entrega al finalizar el intento. Para un tipo desconocido, cuerpo inválido
     o fallo del manejador, registrar el motivo y confirmar para descartar. Si el proceso cae
     antes del `ack`, una reentrega puede repetir el aviso.
- [x] Usar el prefetch de 4 del canal AMQP predeterminado. La prueba con LavinMQ verificó
  cuatro entregas sin confirmar por consumidor con dos réplicas de la misma cola. La
  novena quedó pendiente hasta que se liberó capacidad. Las publicaciones por entrega se
  ejecutan de forma secuencial. Para probar contra un broker local, configurar
  `NOTIFICATION_TEST_AMQP_URL` y ejecutar `make test`.
- [ ] **Diferido.** Instrumentar edad de cola, mensajes listos y sin confirmar, latencia del manejador y
  publicación, y descartes por motivo. Usar valores acotados para etiquetas de métricas.
  Registrar `eventId` cuando sea válido y omitir cuerpos, credenciales y datos de sesión.

**Cierre:** dos instancias compiten por la misma cola. Una instancia segmentada consume solo
los grupos seleccionados y sigue atendiendo el tráfico de audiencia y purga.

## 4. Implementar el reparto por audiencia

- [x] Definir en `AudiencePublisher` los métodos asíncronos
  `publish_to_user(username, notice)`, `publish_to_channel(channel_id, notice)` y
  `publish_to_server(server_id, notice)`. El adaptador usa `messaging.events.v2`,
  `mandatory=False` y una publicación por destino. Reportar si el intento falla para registrar
  el resultado parcial. Una confirmación del broker no prueba entrega al socket.
- [x] Reutilizar `dm.user.<username>` y el UUID sin prefijo para canales. Agregar
  `server.<id>` en `topology.py`. Definir un envelope interno con discriminante propio,
  `eventId`, tipo e identificador de audiencia y un frame validado. Verificar que la clave
  recibida coincida con la audiencia declarada. Enviar al cliente únicamente el frame público.
- [x] Extender el registro local con selectores de audiencia. Reutilizar el índice por usuario
  y el interés por canal. Para canales, la definición del aviso especifica si llega a
  suscritos, observadores o ambos. Tomar el conjunto de sockets bajo el bloqueo y enviar fuera
  de él. Un socket que falla al enviar se limpia con el mismo ciclo de vida de desconexión.
- [x] Implementar el comando de miniatura. Transformar el evento validado en
  `thumbnail-refresh`, con destino al username normalizado. La entrega local y el recorrido
  con una instancia real y varios sockets están verificados. La prueba entre réplicas
  se registra separadamente para no confundir implementación con verificación distribuida.
- [x] Definir el alta y la baja por servidor mediante `server.watch.set`. El endpoint interno
  de Server Service autoriza a propietarios y miembros actuales. `serverId: null` retira
  el interés. El frontend incorporará el comando en una etapa posterior.
- [x] Agregar los enlaces por servidor con conteo local: alta del enlace ante el primer interés,
  baja ante el último, liberación por desconexión, restauración al reconectar el broker y
  reversión del alta local si falla el enlace. Reutilizar el patrón de `bindings.py`.
  Probar sockets de servidores distintos, fallos parciales y revocación de un interés.
- [x] Verificar con Testcontainers la entrega a un observador autorizado y la baja del enlace
  en LavinMQ. El caso usa un stub HTTP de Server Service e inyecta el aviso de audiencia.
- [x] Definir los DTOs y los puertos de consulta de membresías en Messaging y Server Service.
  El [contrato AMQP](../asyncapi/server-membership.md) fija los destinos, la correlación,
  el contexto opaco y los resultados de resolución o fallo.
- [x] Conectar el consumidor compartido de Server Service: validar la solicitud, consultar
  los UUID de servidores activos mediante el puerto de repositorio y una proyección JPQL
  sobre `server_members`, y publicar la respuesta correlacionada. Sin inbox ni outbox.
  Verificado con pruebas del consumidor y publicador y una consulta JPA real sobre H2.
- [x] Conectar el publicador de solicitudes y el consumidor de respuestas de Messaging
  según ese contrato. Intentar primero el aviso al dueño, transportar `{eventId, frame}`
  como contexto y validar la respuesta antes de publicar por cada `server.<id>`.
  El grupo `server.membership` puede segmentarse independientemente de `users.profile`.
  Verificado con Testcontainers: MS, Lavin y sockets reales; captura de la solicitud y
  respuesta simulada de SS, entrega a dos servidores y exclusión de un observador ajeno.

### 4.1. Despacho local configurable: estrategia y contrato

**Decisión:** separar publicación AMQP y despacho local. `RabbitAudiencePublisher` publica
una sola copia por destino. La cola exclusiva de cada instancia recibe esa copia según
sus bindings. Las factories de despachadores seleccionan qué sockets locales reciben el
frame. No se agrega un exchange, una cola ni un binding por modo.

`subscribe` expresa interés en mensajes completos; no verifica qué pantalla está abierta.
`watch.refresh` consulta a SS los canales visibles y actualiza el interés por actividad.
Un socket puede estar simultáneamente suscrito y observando el mismo canal. Sea S el
conjunto de suscritos y W el conjunto de observadores de un canal:

| Valor de `audience.delivery` | Destinatarios locales | Ejemplo |
|---|---|---|
| `subscribers` | S | Recargar el detalle de quienes tienen el canal suscrito. |
| `observers` | W menos S | Actualizar una vista resumida de quienes observan sin estar suscritos. |
| `all` | Unión de S y W, una entrega por socket | Avisar a todos los interesados en el canal. |

El modo se declara por aviso, no mediante una variable global ni un parámetro del frontend.
`ChannelAudience` incorpora `delivery`, con `all` como valor predeterminado. Un valor
desconocido invalida el aviso; no se reemplaza silenciosamente por `all`.
`publish_to_channel(..., delivery=...)` permite elegirlo; `NotificationConsumer` conserva
el modo elegido por el manejador. La clave sigue siendo el UUID del canal sin prefijo.

Conservar `ChannelRefreshFrame` con `type: channel-refresh` y `channelId` **solo para
pruebas** de la infraestructura. La semántica de recargar datos del canal es provisional;
no corresponde a un flujo de negocio aprobado. Si un flujo real lo necesita, revisar
nombre, payload, destinatarios y semántica antes de adoptarlo. Si ningún flujo lo necesita,
eliminarlo del modelo, AsyncAPI y las pruebas que lo usen, sustituyendo su fixture si
fuera necesario. No se agrega un productor de negocio ni un manejador frontend.
Solo admite audiencia de canal y su UUID debe coincidir con el de la audiencia.
La miniatura conserva su restricción actual: dueño o servidor.

### 4.2. Template method y factories

| Componente | Responsabilidad |
|---|---|
| `AudienceDispatcher` | Plantilla común: seleccionar destinatarios bajo el lock del registro, serializar el frame y enviar fuera del lock. Un fallo de socket usa la limpieza existente. |
| Despachadores de canal | Implementar solo el predicado de selección para suscritos, observadores sin suscripción o unión. |
| `ChannelDispatcherFactory` | Resolver el despachador por `ChannelAudience.delivery` mediante un catálogo explícito. |
| `UserDispatcherFactory` | Crear el despachador actual: todas las conexiones del usuario. Reutilizar el índice por username. |
| `ServerDispatcherFactory` | Crear el despachador actual: conexiones que observan ese servidor. |
| `AudienceDispatcherFactory` | Delegar por tipo de audiencia a su factory. El consumidor AMQP no conoce los modos de canal. |
| `ConnectionRegistry` | Conservar intereses y bindings; ofrecer selección local y envío con limpieza. No implementar reglas de modo dentro del consumidor AMQP. |

Las vistas de intereses usadas por los predicados son inmutables. No se realiza I/O bajo
el lock. Se selecciona cada socket una sola vez: `all` no se implementa enviando primero
a S y luego a W. La deduplicación vale dentro de una entrega; no elimina reentregas AMQP
ni dos avisos independientes que coincidan en un socket.

Usuarios y servidores respetan la misma plantilla y sus factories desde esta etapa.
Sus políticas adicionales quedan pendientes hasta definir cómo el frontend registra
esos intereses. No se inventan estados de usuario o servidor que MS todavía no conoce.
Las firmas públicas actuales de entrega por usuario y servidor pueden delegar en el
despachador común para conservar compatibilidad con sus pruebas y consumidores.

Las factories son de despacho local; no se llaman `Publisher` para diferenciarlas del
adaptador que publica en Lavin. Agregar un modo exige registrar un predicado, ampliar
el contrato y probar destinatarios incluidos y excluidos. No agrega ramas al consumidor.

### 4.3. Implementación y verificación de este ajuste

- [x] Incorporar el modo y el frame de canal; actualizar AsyncAPI y validaciones cruzadas.
- [x] Implementar plantilla, factories y selectores de canal, usuario y servidor con las
  políticas anteriores. Mantener los mensajes persistidos en sus flujos actuales.
- [x] Conectar `publish_to_channel`, el consumidor y el registro local. Probar exclusiones,
  solapamientos, ausencia de interés, modo inválido, clave incorrecta y limpieza de sockets.
- [x] Agregar un fixture pytest con Testcontainers que levante tres réplicas reales de MS
  en un único proyecto Compose. Compartir PostgreSQL, Redis y Lavin del Compose existente;
  usar puertos dinámicos y eliminar el proyecto completo al terminar cada caso.
- [x] Verificar que un solo consumidor de origen procesa el aviso y que dos réplicas con
  sockets del dueño lo reciben, mientras una tercera sin ese usuario queda excluida.
- [x] Verificar los tres modos de canal con sockets distribuidos entre réplicas y un
  socket perteneciente a ambos conjuntos. Cada destinatario recibe exactamente un frame.
- [x] Ejecutar pruebas relacionadas, suite completa con cobertura y lint. Registrar
  resultados; no implementar límites de acumulación, observabilidad ni rollback.

**Verificación del ajuste:** 373 pruebas exitosas en la suite general, cobertura 95,19 %
y lint correcto. Las seis integraciones Compose pasaron por separado: dos casos nuevos
con tres réplicas reales y los cuatro casos anteriores de WebSocket. Los siete skips
de la suite general incluyen esos seis casos que requieren Compose y el caso que
requiere `NOTIFICATION_TEST_AMQP_URL`. Se mantiene el máximo de dos casos concurrentes.
El fixture inicia una réplica para inicializar el esquema y luego escala a tres; no
valida migraciones simultáneas contra una base vacía. El frontend sigue pendiente.

**Cierre funcional de la etapa 4:** completo para el alcance acordado. Los tres niveles
de audiencia utilizan template method y factory. Los tres modos de selección se
implementan solo en canales: suscritos, observadores sin suscripción y unión sin duplicados.
Usuario tiene una política: todas sus conexiones. Servidor tiene una política: sus
observadores. Las políticas adicionales para usuario y servidor son una extensión futura;
requieren definir y registrar sus intereses desde el frontend. No bloquean la etapa 5.
El límite de acumulación, observabilidad y ensayo de rollback siguen diferidos.

**Cierre:** el aviso llega a todas las instancias interesadas y solo a los sockets
correspondientes. La audiencia de servidor se activa después de acordar y probar su autorización.

## 5. Integrar al cliente y desplegar el primer aviso

- [x] Integrar la publicación en User Service según el punto de integración de la etapa 1.
  Probar el exchange configurable, la clase que construye la clave y que la publicación
  ocurre después del commit.
- [ ] Validar AsyncAPI con una herramienta compatible con la versión 3 y verificar que sus
  ejemplos validen con los modelos Pydantic implementados. Documentar el comando reproducible
  en `docs/asyncapi/` e incorporarlo al control de cambios del contrato.
- [ ] Registrar `thumbnail-refresh` en el cliente WebSocket. Recargar solo la miniatura
  del usuario indicado. Si la URL es estable, usar el mecanismo de revisión o invalidación
  de caché del frontend para que recargue la imagen.
- [ ] Agrupar avisos repetidos por recurso y limitar las consultas concurrentes. Conservar un
  refresco al reconectar y el mecanismo periódico acordado. Probar que el cliente converge
  después de perder un aviso y que una ráfaga no dispara una consulta por frame.
- [ ] Ejecutar pruebas de contratos, configuración, registro, validación, confirmaciones y
  descarte. Ejecutar una integración con el broker real que cubra consumo compartido, réplica
  segmentada, varias instancias WebSocket, reconexión y ausencia de bindings coincidentes.
  Ejecutar los tests de canales, DMs y purga, y correr `make test` y `make lint`.
- [ ] Desplegar primero el soporte del aviso AMQP interno en todas las instancias de audiencia
  y el manejo del frame en el cliente. Desplegar luego el consumidor de origen y su comando
  en todas las réplicas elegibles. Habilitar la publicación del productor al final. Verificar
  grupos activos con consumidores y comprobar una actualización de punta a punta.
- [ ] **Diferido.** Ensayar el rollback. Deshabilitar primero la publicación, esperar a que las entregas
  pendientes se procesen o expiren y después retirar el soporte. Para cambiar qué despliegue
  consume un grupo, arrancar el nuevo antes de retirar el anterior. Confirmar que ambos usan
  la misma cola y que siempre queda un consumidor activo.

**Cierre:** una actualización de miniatura genera `thumbnail-refresh` y el cliente muestra
la imagen nueva. Una caída del flujo de avisos se recupera con el refresco del cliente.

## Procedimiento para agregar un evento después de implementar el plan

### En el productor

1. Identificar el cambio de estado, el momento desde el cual puede consultarse y el recurso
   que el cliente debe refrescar. Confirmar que perder el aviso es aceptable.
2. Elegir un grupo existente cuyo presupuesto de latencia y política de retención sean
   adecuados. Definir una clave con un segmento por parte, por ejemplo
   `users.profile.avatar-updated.v1`. Confirmar con Messaging el nombre y el esquema antes
   de publicar. Un grupo nuevo requiere declarar su cola y habilitar un consumidor.
3. Actualizar AsyncAPI con la clave exacta, el exchange y un ejemplo. Incluir un UUID
   `eventId`, `source`, `type`, `version` y un objeto `payload` con los identificadores
   necesarios. Mantener estable el identificador si se vuelve a intentar la misma publicación.
4. Publicar después de que el cambio sea consultable. Usar el cliente AMQP del productor.
   Registrar los fallos de publicación como fallos del aviso, sin revertir el cambio de
   estado ya confirmado. Probar que la publicación usa el exchange y la clave acordados.
5. Habilitar el productor después de confirmar que todas las réplicas elegibles de Messaging
   tienen el nuevo manejador y que la audiencia y el cliente entienden el aviso.

### En Messaging y el frontend

1. Agregar el modelo Pydantic de la entrada y una entrada al registro para
   `(origen, grupo, tipo, versión)`. Si se reutiliza el grupo y la versión, su binding ya
   coincide. Actualizar el catálogo de colas solo si cambia el grupo o la versión enlazada.
2. Crear un comando con `execute(event)`. Resolver la audiencia con datos autorizados y
   devolver los avisos con destinos tipados. Para un tipo nuevo que use una invalidación
   existente, reutilizar el frame y su manejo en el cliente.
3. Si cambia el frame o aparece una audiencia nueva, actualizar AsyncAPI, el selector local
   y el cliente según corresponda. Probar explícitamente destinatarios permitidos y excluidos.
   Si el comando genera varios destinos, verificar publicaciones parciales y avisos duplicados.
4. Probar un ejemplo válido, un payload inválido y una clave que no corresponda al cuerpo.
   Verificar una entrega a través del broker y su recuperación por consulta. Para una versión
   incompatible, aplicar el orden de despliegue y drenaje de la
   [propuesta de topología](../realtime-notifications.md#introducir-una-versión-incompatible).


## Ampliacion compatible del aviso de TN

- [x] US captura uploadId junto con username y publica despues del commit en ambos
  ordenes de confirmacion: aprobacion antes de TN o TN antes de aprobacion.
- [x] MS valida y conserva uploadId en el aviso al propietario, el contexto de consulta
  a SS, la respuesta y el reparto a servidores. Acepta el mensaje anterior sin ID.
- [x] Actualizar AsyncAPI, ejemplos y pruebas del contrato. Desplegar MS antes de US.

El crop se persiste en AvatarUpload y es compartido por original y TN. Se consulta
por el endpoint de TN; no se copia en la notificacion ni exige consultar el perfil.
El cliente debera renovar crop y bytes al refrescar TN. Un PATCH de crop aislado no
publica este aviso actualmente. uploadId no es una revision de bytes o recorte: no
usarlo para omitir una recarga explicita ni para restaurar un avatar anterior.
La implementacion funcional del frontend y su cache permanece pendiente.


Verificacion de la ampliacion: US completo 577 tests sin fallos ni omisiones, cobertura
JaCoCo de lineas 91,23 %, compilacion y Spotless correctos. MS completo 380 tests con
cobertura 95,21 % y make lint correcto. Los seis casos Compose/Testcontainers pasaron
con dos workers; incluyen difusion por servidor y entre replicas con uploadId.
Los siete casos omitidos en la suite base se ejecutaron aparte: seis del stack y
un caso de reparto AMQP con LavinMQ descartable. Los siete pasaron.
