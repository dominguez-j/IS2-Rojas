# Plan de notificaciones reactivas y refresco de miniaturas

**Estado:** F1 a F4 implementadas. F4 se verificó con WebSockets reales en el
stack aislado. F5 reconcilia las TN activas y reintenta la suscripción al servidor por separado.

**Repositorio efectivo:** `/home/mateo/mis-proyectos/is2-tp-grupal/union_frontend`.
**Branch evaluada:** `feat/JIRA-377-eventos-arbitrarios-por-websocket`.
**Revisión inicial:** `944a77a`. El nombre de la carpeta no se usa para inferir el remoto;
se conserva el `origin` que ya está configurado.

**Referencias:** [arquitectura](../architecture.md), [cachés](../cache-conventions.md),
[entornos](../environments.md) y [resolución por plataforma](../platform-resolution.md).
El contrato de MS usa `thumbnail-refresh`, `server.watch.set` y `server.watch.set.ack`.

## 1. Evaluación del estado actual

| Pieza existente | Comportamiento observado | Consecuencia para el diseño |
|---|---|---|
| `features/server/data/MessagingSocket.ts` | 710 líneas; conexión diferida, token actual, reconexión con backoff, refresh tras cierre 4401, nonce/ack, cursor de canal, DMs y actividad. | Conservar el transporte y sus garantías; incorporar notificaciones sin reescribir el chat. |
| `MessagingSocket.handleMessage` | Parsea JSON y despacha con un switch. Desconocidos se omiten. El cast a objeto no protege contra JSON `null` antes de leer `type`. | Validar la forma del JSON y separar el registro de notificaciones. |
| Consumidores del socket | Hay conjuntos de callbacks de actividad, DMs y reconexión; el mapa de canal admite un solo callback por canal. | Un socket compartido exige múltiples oyentes de canal con bajas independientes. |
| Composición de rutas | Home, ajustes de servidor y ajustes de canal construyen objetos `MessagingSocket`. Solo escuchar/enviar por sus APIs determina si abren una conexión. | Tres construcciones no prueban tres conexiones activas. Tampoco hay hoy un propietario único de sesión que garantice una sola. |
| Repositorios reactivos | `shared/repository` implementa `RepositoryImpl`, `Store`, mappers y flatteners RxJS; Store usa Signals. | Reutilizar estas piezas para consultas y estado. No agregar otra librería reactiva. |
| `PublicProfileCatalog` | Entradas por username, caché primero, lotes de ocho, concurrencia cuatro, usuarios en vuelo y descarte de publicaciones antiguas. | Reutilizar catálogo y revisiones; evitar un catálogo paralelo de perfiles. |
| `HttpPublicProfileRepository.refreshSummary` | Consulta perfil público y TN; `getProfile` también consulta avatar completo. | Ninguno representa un refresco exclusivo de TN. Hace falta una operación nueva y acotada. |
| Caché pública de TN | Guarda bytes por uploadId; no persiste URLs firmadas. Reutiliza bytes si ya hay TN para ese upload. La escritura requiere metadata de perfil compatible. | Ese acoplamiento actual debe retirarse: permitir entradas de TN independientes aun cuando no exista perfil local. |
| Almacenamiento nativo | El archivo de TN usa un nombre estable por usuario y MIME. | Reemplazar bytes en la misma URI puede no actualizar la imagen renderizada. Versionar la URI local. |
| `ProfileProvider` | El compacto propio prioriza el perfil completo y su foto; las filas propias usan esa proyección. | Refrescar solo el resumen público puede dejar sin cambios la TN propia visible. Separar las proyecciones de TN y avatar original. |
| Servidor observado | El frontend todavía no implementa `server.watch.set` ni procesa su ack/error por requestId. | Agregar control de interés deseado y confirmado. `watch.refresh` no reemplaza ese comando. |
| Periodicidad | No existe una abstracción compartida que despache comandos de TN periódicamente. La actividad de usuario incluye pointermove y otras interacciones. | No usar cada movimiento del puntero como disparador de consultas ni como reset de frescura. |

**Diagnóstico ejecutado sin cambios funcionales:** typecheck y lint correctos; 159 suites
y 1.254 tests exitosos. Se usó Node 22.23.2 instalado en WSL; `.nvmrc` solicita 22.22.0.
No se instalaron dependencias ni se modificó el lockfile. Esta línea describe la revisión
evaluada, no valida todavía la arquitectura propuesta.

### Valoración de la propuesta

La propuesta separa correctamente transporte, interpretación y efectos. Permite agregar
avisos registrando handlers sin modificar la recepción del socket, y unifica los disparos
real-time, periódicos y de reconexión. Los principales riesgos están en crear dos lugares
que ejecuten comandos, un contexto global sin límites, una cola FIFO que acumule consultas
repetidas o un temporizador que nunca venza si recibe resets continuos.

Se adopta esta precisión: el **handler de frame valida y construye** un comando; el
**ejecutor ejecuta** el comando. La factory final devuelve comandos, no handlers. El
estado visible sigue perteneciendo a los stores actuales.

## 2. Alcance de la primera implementación

- Recibir `thumbnail-refresh {username}` y refrescar únicamente su TN.
- Conservar mensajes, DMs, actividad, ack/error y reconexión existentes.
- Tener un solo socket de mensajería por sesión dentro de una instancia de la app.
  Otra pestaña del navegador puede tener su propia sesión de ejecución y otro socket.
- Registrar el servidor observado para recibir TNs de sus miembros.
- Todo aviso válido de TN consulta y actualiza su caché, incluso si el usuario no está
  visible o todavía no tiene una entrada local. Aplicar las cuotas y el desalojo existentes.
- La reconciliación periódica inicial cubre al dueño y usuarios representados en pantalla.
  Eso no limita el procesamiento de avisos recibidos. Las entradas fuera de pantalla
  siguen siendo cacheables y se revalidan al usarse si su plazo de frescura venció.
- Ejecutar la misma arquitectura en web, Android e iOS.
- Descartar avisos automáticos desconocidos, mal formados o fallidos sin toast.
  Los errores de acciones explícitas del usuario conservan su tratamiento actual.

No se implementan otros eventos de negocio, permisos por notificaciones, persistencia de
comandos, brokers en el cliente ni soporte funcional de `channel-refresh`. Ese frame de MS
es provisional y exclusivo de pruebas; el frontend lo ignora hasta acordar un flujo real.

## 3. Arquitectura propuesta

Recorrido:

`MessagingSocket → frames$ → RealtimeCommandFactory → RealtimeCommandExecutor → puertos → stores existentes`

Los eventos internos de temporizador y reconexión también pasan por la factory, con un
origen explícito. Solo existe un ejecutor de comandos por sesión. Cada componente se
construye en el composition root de Expo Router.

### 3.1. Transporte reactivo

Implementar `ReactiveMessagingSocket` como wrapper separado, con el contrato
`RealtimeEventSource`: `frames$`, `connectionState$`, `start()` y `dispose()`.
Los Subjects son privados y los consumidores reciben Observables de lectura. El wrapper
decora la factory `createSocket` del transporte heredado y reutiliza su autenticación,
refresh de sesión y backoff. El wrapper sigue separado del protocolo del chat. La única
adaptación del cliente existente es el registro de varios oyentes por canal, necesario
para compartirlo sin que una vista desuscriba a otra.

`RealtimeProvider` recibe una factory desde `_layout.tsx`, crea el runtime en el efecto y
lo dispone al salir/cambiar de cuenta. Signals publica la disponibilidad del recurso
sin copiarla a useState ni introducir un uso directo de useSyncExternalStore. Esto reutiliza
la integración reactiva existente y conserva la regla de no conectar durante render.
Home y ajustes reciben `runtime.messagingSocket`:
es la misma instancia que usa el wrapper, no otro cliente ni otra conexión. La API actual
de MessagingSocket no permite observar frames crudos de una instancia arbitraria ya
creada; el punto de integración es su factory `createSocket` al componer el runtime.

- `frames$` es una fuente caliente, compartida y sin replay. Suscribirse no vuelve a
  ejecutar un aviso histórico ni crea otra conexión física.
- El wrapper parsea y valida la forma del JSON antes de pasarlo al cliente heredado:
  rechaza texto inválido, `null`, arrays, escalares y objetos sin type string. El nuevo
  pipeline recibe el objeto parseado. El cliente heredado mantiene su segundo parseo
  interno; esta migración comparte su transporte sin reescribir su parser privado.
  Los futuros handlers validarán cada notificación con Zod.
- La recepción publica el objeto y conserva el despacho de protocolo actual. La factory
  de notificaciones omite los tipos del chat que no le pertenecen: no ejecuta efectos dos veces.
- Un frame inválido o una desconexión no llama `Subject.error` ni termina el stream.
  Un fallo de un handler tampoco debe impedir procesar el siguiente frame.
- El interés del runtime de notificaciones cuenta para mantener y reconectar el socket,
  incluso cuando no haya un canal abierto, DMs ni oyentes de actividad.
- Las emisiones de estado distinguen conexión inicial, listo, desconectado y dispuesto.
  El evento de reconciliación por reconexión se emite al recibir `ready`, no al crear TCP.
- Ignorar callbacks de un WebSocket físico antiguo después de crear su reemplazo.
  Mantener el refresh de sesión de `ApiClient`; no introducir un segundo flujo JWT.

No envolver la fuente push en `RepositoryImpl`: esa clase modela consultas con loading,
éxito y error. Reutilizar RxJS para eventos y RepositoryImpl/Store para los datos consultados.

### 3.1.1. Nonces, replays y generaciones de conexión

No son el mismo mecanismo:

| Mecanismo | Qué resuelve | Qué no garantiza |
|---|---|---|
| Nonce de acción existente, UUID aleatorio creado por el cliente | Correlaciona un envío/edición/borrado con su ack/error y su promesa en vuelo. | No autentica un frame ni deduplica avisos automáticos de TN. |
| Subject sin replay | Un nuevo observador no vuelve a ejecutar frames ya recibidos. | No impide que el servidor entregue otra copia del mismo evento. |
| Referencia de socket y generación local | Ignora callbacks de un socket reemplazado o de un runtime dispuesto, antes de entregarlos al cliente heredado o al stream. | No constituye protección criptográfica contra replay de red. |
| eventId o revisión de recurso, cuando el contrato los incluya | Permiten deduplicación de eventos o descarte de revisiones antiguas con reglas explícitas. | uploadId por sí solo no es un contador temporal ni una revisión de bytes de TN. |

F1 conserva los nonces actuales y no modifica el protocolo de MS. Cada conexión física
recibe una generación creciente. Los callbacks comprueban referencia y generación, y
dispose invalida ambas antes de cerrar el cliente y completar los streams. Un refresh de
token que termina tras dispose no reabre el runtime, usando el cierre definitivo del
transporte heredado. Un runtime nuevo construye otra instancia, sin reutilizar uno cerrado.

Una copia recibida por la conexión vigente sigue siendo un frame nuevo para esta fuente:
no se elimina por igualdad de JSON. Los comandos de TN podrán agruparse por recurso en F2.
La autenticidad y vigencia de la sesión siguen dependiendo de TLS, JWT y la validación
existente del backend. Un nonce en el frontend no sustituye esa validación; una garantía
adicional contra replay de protocolo requeriría acordar IDs/secuencias y validarlos en MS.


### 3.2. Registro, handlers y factory de comandos

| Contrato propuesto | Responsabilidad |
|---|---|
| `RealtimeInput` | Unión discriminada por origen: socket, temporizador o ciclo de vida. |
| `FrameCommandHandler` | `createCommand(input: unknown): RealtimeCommand | null`; valida y construye, sin HTTP ni ejecución. |
| `FrameHandlerRegistry` | Registrar handlers por `(origin, type)` y resolverlos. Rechazar registros duplicados al componer. |
| `RealtimeCommandFactory` | Comprobar el discriminante, resolver el handler y devolver comando o null. Contener errores de validación. |
| `RealtimeCommand` | Clave de recurso, política de agrupación y `execute(context): Promise<CommandOutcome>`. |
| `RealtimeCommandExecutor` | Agrupar, acotar concurrencia, ejecutar, aislar fallos y notificar resultados al controlador. |

`ThumbnailRefreshFrameHandler` usa un esquema Zod con `type: thumbnail-refresh` y username
canónico de MS (`^[a-z0-9._-]{3,22}$`). Tolera campos desconocidos para evolución aditiva,
sin convertirlos en parámetros ejecutables. No normaliza entradas inválidas para aceptarlas.
Un frame válido construye `RefreshThumbnailCommand(username, uploadId)` con clave
`thumbnail:<username>`. El campo obligatorio sigue el contrato descrito en 3.4.1.

El registro de origen socket no admite comandos internos como `thumbnails.reconcile`.
Un servidor no puede dispararlos solamente enviando ese string en un frame. Los eventos
internos se crean localmente con un tipo y origen controlados.

La factory es una sola fachada sobre el registro; no hace falta otra factory que vuelva
a resolver el mismo tipo. El handler implementa la interfaz base y el registro conserva
su instancia sin estado por evento. Solo se crea un comando por entrada admitida.

### 3.3. El «universo»: contexto de ejecución tipado

Usar `RealtimeCommandContext` inyectado y ligado a la sesión. Contiene puertos mínimos:

- `thumbnails`: consultar/invalidatear una TN y publicar su resultado en la fuente canónica.
- `interests`: consultar el usuario propio, usuarios visibles y servidor deseado.
- `session`: generación activa y estado de disposición para descartar resultados tardíos.
- `clock`: reloj inyectable para comprobar vencimientos sin depender del reloj real en tests.

Los comandos no reciben componentes React, setters dispersos, tokens, DOM, un singleton
global ni acceso libre al ApiClient. El adaptador HTTP implementa el puerto de TN. El
controlador procesa el resultado del comando y reinicia el período correspondiente.
Si luego un comando necesita otra capacidad, se agrega un puerto específico al contexto.

### 3.4. Ejecución y agrupación

- La concurrencia global inicial es cuatro para trabajos de usuarios distintos, no uno.
  Hacerla configurable en el ejecutor. Un controlador único puede iniciar varias tareas;
  una cola solo garantiza ejecución serial si espera cada tarea antes de retirar la siguiente.
  Compartir el presupuesto con las consultas de resumen existentes para no sumar dos pools.
- Para invalidaciones de TN, mantener como máximo una ejecución en vuelo y una intención
  pendiente por username. Ejemplo: A1 y B1 pueden ejecutarse juntos; otro aviso de A
  comparte o actualiza la intención pendiente de A, sin bloquear a B.
- «Duplicados» significa intenciones equivalentes de volver a consultar el mismo recurso,
  no igualdad comprobada del mensaje. Puede haber una copia por usuario y otra por servidor,
  una reentrega AMQP o dos cambios reales de TN. El frame actual no incluye eventId: no se
  puede deduplicar su transporte exactamente. Se agrupan invalidaciones porque la consulta
  devuelve el estado vigente; no porque se sepa que todos los frames son el mismo evento.
- Un aviso recibido durante una consulta marca una intención pendiente. Al terminar,
  ejecutar como máximo una consulta adicional que cubra los cambios recibidos durante ella.
  No suponer que compartir la promesa antigua garantiza observar ese cambio posterior.
- Conservar la agrupación temporal de ráfagas: esperar 250 ms de silencio por clave,
  con un máximo de un segundo desde la primera intención pendiente. Al vencer esa ventana,
  el trabajo queda listo para el ejecutor; el límite no promete completar la red en un segundo.
  La ventana se aplica por username, no globalmente. Si sigue habiendo trabajo en vuelo
  para esa clave, conservar una sola intención pendiente y ejecutarla cuando pueda hacerlo.
  Propósito: una copia por usuario, otra por servidor y varios cambios seguidos suelen
  pedir el mismo estado vigente. Una FIFO ejecutaría un GET por frame; agrupar evita ese
  costo sin perder el objetivo de consultar el estado final. Costo: hasta 250 ms de demora
  habitual en iniciar una consulta, hasta un segundo de ventana con tráfico continuo.
  Mantener ambos valores configurables e inyectables en tests. Un debounce sin límite
  podría postergar indefinidamente el trabajo; el máximo de un segundo evita ese problema.
  Esta es una optimización de invalidaciones, no un requisito de orden ni una política
  apropiada para comandos cuyos efectos individuales deban conservarse. Nunca retrasar
  acks del chat por esta ventana: solo afecta comandos automáticos de refresco de TN.
- Priorizar al usuario propio sobre la reconciliación periódica de terceros. No bloquear
  mensajes/DMs detrás de consultas de TN.
- Cada aviso válido encola una invalidación cacheable aunque el username no esté visible.
  Si no existe TN local, crear su entrada independiente sin consultar ni fabricar metadata.
  La cuota puede desalojarla inmediatamente si corresponde; no se garantiza retención infinita.
- Al perder interés, retirar trabajo periódico pendiente de esa vista, pero conservar el
  refresco solicitado por un aviso. Una petición solo publica si su sesión y revisión siguen
  siendo válidas, independientemente de si la fila continúa visible.
- Cada resultado es explícito: actualizado, sin cambios, sin imagen, error transitorio o
  cancelado. La ausencia de metadata de perfil no es un motivo para diferir el comando.
  Conservar valor previo ante fallo técnico.
- Una excepción no termina el ejecutor. Logout cancela pendientes y bloquea publicaciones
  tardías; desuscribir RxJS no equivale a abortar automáticamente una promesa HTTP.

Reutilizar los flatteners donde encajen. `switchMap` global cancelaría usuarios distintos,
`concatMap` global serializaría todo y `exhaustMap` solo perdería el aviso llegado durante
la consulta. El agrupamiento es una política de comandos de invalidación, no una regla
universal para todos los futuros eventos. No se exige orden global entre recursos.
Para un recurso se evita que una respuesta vieja sobrescriba una más nueva mediante
revisiones/commits; la cola por sí sola no ordena las respuestas de tareas paralelas.

### 3.4.1. UploadId en el evento

US incluye `uploadId` en el evento y MS lo propaga al frame público. El handler del
frontend exige un UUID válido y descarta frames sin el campo.
La consulta de F3 se resolverá por username en ambos casos.

El campo identifica el upload del avatar del que deriva la TN; no es una URL firmada ni
necesariamente una revisión de sus bytes procesados. Un crop o regeneración puede mantener
el mismo uploadId. No usarlo para saltarse la consulta de TN ni para ordenar avisos viejos
y nuevos: los identificadores son opacos. El endpoint por username devuelve la TN vigente,
su identidad y una URL autorizada; no construir rutas de GCS a partir del identificador.

Si la respuesta vigente tiene otro uploadId, prevalece esa respuesta, no el aviso potencialmente
atrasado. No restaurar un upload anterior porque su evento llegó último ni reintentar en
bucle esperando que el backend vuelva al identificador del frame. Para evitar descargas
por identidad exacta, primero haría falta un `thumbnailRevision`/hash inmutable que cambie
con los bytes y esté definido por el productor; esa extensión queda fuera de esta entrega.

### 3.5. Refresco exclusivo de TN y caché

Agregar el puerto `ThumbnailRefreshRepository` y su adaptador HTTP junto a perfiles.
El comando consulta `Endpoints.users.avatarThumbnail(username)` y descarga su URL temporal
si hay imagen. No llama a `Endpoints.users.profile` ni a `Endpoints.users.avatar`.

Separar tres recursos lógicos, cada uno con su puerto, entrada canónica, frescura y revisión:

| Recurso | Consulta | Invalidación y almacenamiento |
|---|---|---|
| Metadata de perfil | `Endpoints.users.profile(username)` | Alias, descripción, estado e identidad. No invalida ni borra bytes de imágenes por actualizarse. |
| Avatar original | `Endpoints.users.avatar(username)` y descarga | Imagen original, su uploadId y crop para render/edición; independiente de TN. |
| TN | `Endpoints.users.avatarThumbnail(username)` y descarga | Bytes, uploadId de origen, URI, datos de presentación de TN y fecha de confirmación; admite entrada sin perfil. |

Reutilizar los adaptadores de almacenamiento y sus cuotas. Las fronteras de recurso no
exigen tres bases físicas ni otra librería de caché. Sí exigen eliminar las reglas que
obligan a guardar metadata antes de TN o que borran TN al escribir un perfil con otro
avatarUploadId. Separar la revisión de perfil de la revisión de imagen: una modificación
de alias no debe cancelar una consulta válida de TN.

El catálogo de perfiles pasa a componer proyecciones de esos recursos. No crear un segundo
catálogo completo ni copiar TN en múltiples stores como fuentes de verdad. Los cargadores
existentes de resúmenes y aperturas delegan cada imagen al recurso correspondiente; una
respuesta de perfil no escribe por su cuenta una TN antigua. Todas las escrituras de TN,
provengan de un aviso o de una apertura, respetan su misma generación y sus revisiones.

Una invalidación de TN consulta solo TN, incluyendo usuarios desconocidos y fuera de
pantalla. Crear la entrada de imagen sin inventar alias, presencia ni IDs de perfil.
Un fallo de metadata no impide guardar la TN. Un fallo de TN no invalida el perfil ni
el avatar original. Una acción de negocio que afecte varios recursos podrá invalidarlos
explícitamente por separado; no se convierte toda lectura en una recarga conjunta.

Versionar el schema de almacenamiento y adaptar datos anteriores: conservar blobs legibles
como entradas de imagen independientes, tolerar entradas parciales y desalojar solo registros
incompatibles según la política de su recurso. Mantener la cuota pública de TN vigente y
su LRU aun cuando no exista metadata. No extender la cuota ni persistir URLs firmadas.

Una notificación explícita permite forzar revalidación de TN aunque el uploadId no haya
cambiado: el frame no contiene revisión de TN y no prueba que sus bytes sean idénticos.
La reconciliación periódica vencida también debe revalidar los bytes: reutilizar siempre
la imagen por igualdad de uploadId impediría recuperar una regeneración cuyo aviso se
perdió. Usar validadores HTTP solo si la respuesta de imagen los ofrece y su semántica
está verificada; sin esa evidencia, descargar la TN de nuevo. Se limita ese costo a los
usuarios relevantes y al presupuesto de concurrencia. No se fuerza la recarga de todos
los perfiles guardados en disco.

No interpretar fallo de red o 5xx como avatar eliminado. Una respuesta autoritativa con
uploadId/url nulos distingue ausencia de avatar de TN todavía no disponible siguiendo
`AvatarThumbnailResponse`. Mantener esa diferencia en el resultado y las pruebas.

En web, reutilizar IndexedDB y renovar/revocar object URLs respetando su ciclo de vida.
En native, crear un nombre local con revisión nueva al cambiar bytes; actualizar índice
y store antes de retirar el archivo anterior. No depender de sobrescribir la misma URI
para que Image invalide su caché. Nunca persistir URLs firmadas ni agregar parámetros
de versión a su firma. El token tampoco se guarda con el evento o los bytes.

### 3.6. Proyección de TN propia y de terceros

Las superficies pequeñas deben observar la TN del catálogo; el modal de perfil completo
y el editor mantienen su avatar original. Incorporar una proyección de TN propia al
ProfileProvider sin ejecutar `refreshProfile()` como sustituto del comando.

La metadata propia sigue siendo autoritativa para alias, estado y descripción. La
proyección de imagen no reemplaza el perfil completo ni sus campos de edición. No usar
un URI de TN como si fueran bytes originales sobre los que volver a aplicar el crop.
El renderer actual `Avatar` aplica el crop recibido a la imagen; por eso la proyección
debe distinguir TN procesada y avatar original. Para TN ya recortada entregar `crop: null`
al renderer, conservando el crop original en metadata para el editor. Para el original
conservar su crop. Verificar con fixtures de ambos tipos antes de modificar proyecciones:
si el backend entrega una TN sin recortar, registrarla expresamente como tal y aplicar
su crop; no inferirlo solo por la extensión o por el aspecto de la URI.

Los hooks de miembros, autores y DMs derivan la imagen desde la misma entrada reactiva.
No invalidar listas completas de servidores, miembros o mensajes por un cambio de TN.
Las referencias activas de esos hooks registran usernames en un catálogo de intereses
con conteo: dos superficies con el mismo usuario no crean dos temporizadores ni dos GET.

## 4. Despachador periódico y ciclo de vida

Definir `PeriodicEventDispatcher<Event>` independiente de WebSocket y de React, con
`start`, `stop`, `reset`, `pause`, `resume` y reloj/scheduler inyectables. Usa `setTimeout`
reprogramable, no un setInterval que encole trabajo aunque el anterior no haya terminado.
El callback despacha eventos al pipeline; no realiza HTTP directamente.

El período predeterminado es **300.000 ms (cinco minutos)**. La abstracción acepta valores
finitos mayores o iguales a **1.000 ms (un segundo)**, configurables por tarea en la
composición. Rechaza valores inferiores, NaN e infinitos. No impone un mínimo de 60 segundos.
Una tarea futura puede reconciliar cada segundo sin cambiar la abstracción. Los avisos
real-time, una reconexión y una acción manual no quedan sujetos al período mínimo.

Un controlador de reconciliación mantiene vencimientos por recurso y usa el despachador
para el próximo vencimiento. No hace falta un timer físico por cada fila. Emite una entrada local `thumbnail-reconcile` por recurso vencido. El registro de
  origen `timer` la convierte en un comando con la misma clave que los avisos WebSocket.

- Solo un refresco remoto exitoso reinicia la frescura de ese recurso. Recibir un frame,
  fallar, agrupar trabajo o mover el puntero no cuenta como refresco exitoso.
- El éxito de A no cambia el vencimiento de B. Un flujo continuo de avisos de A no
  posterga la reconciliación de B.
- Un fallo conserva el recurso pendiente pero impone un próximo intento periódico;
  nunca programar inmediatamente en bucle un vencimiento que ya está en el pasado.
- Reset elimina el timeout anterior y calcula el siguiente. No agrega otro timeout.
- Al entrar en background, pausar el proceso periódico. Al volver a primer plano,
  reconciliar una vez los recursos vencidos y programar el siguiente plazo; no reproducir
  todos los ticks perdidos. Web usa visibilidad/foco con protección de APIs; native AppState.
- No conectar esta política directamente a `subscribeToUserActivity`: hoy ese helper
  recibe pointermove. Reutilizar solo las partes útiles o crear un adaptador de ciclo de
  vida separado, con variantes de plataforma cuando corresponda.
- Tras `ready` de una reconexión, reconciliar TNs relevantes una vez, conservando el
  refresco REST de DMs y los cursores de canal existentes.
- Al cerrar sesión, detener timers, desuscribir streams y cambiar la generación activa.

## 5. Un socket de sesión y observación de servidor

Componer un runtime de sesión autenticada desde `src/app/_layout.tsx`, con acceso a los
repositorios ya compuestos de ProfileProvider. Exponer transporte y controladores mediante
un contexto compartido. Home y ambos ajustes consumen ese contexto en lugar de crear
MessagingSocket. No mover decisiones HTTP a las Views ni el runtime al design-system.

El lifecycle debe soportar StrictMode: una limpieza seguida de un montaje recrea recursos
usables; no reutiliza un MessagingSocket cerrado con `closedByUser=true`. El cambio de
cuenta o logout invalida la generación incluso si una promesa anterior sigue en vuelo.

Antes de compartir el socket, cambiar el mapa de un callback por canal a un conjunto de
oyentes con bajas independientes. Enviar un `subscribe` al primer interés y `unsubscribe`
al último. Conservar el mayor cursor conocido para reconexión; una segunda superficie no
puede bajar ese cursor. Probar explícitamente esta modificación con los consumidores actuales.

El problema concreto del mapa actual es este: `subscribe(canal, A)` guarda A y luego
`subscribe(canal, B)` hace `Map.set`, que reemplaza A por B. La función de baja de A
ejecuta `delete(canal)` y envía unsubscribe aunque B todavía lo necesite. La incompatibilidad
es con varios consumidores locales del mismo canal, no con WebSocket ni con RxJS. Un único
consumidor por canal no presenta ese conflicto. Un nuevo consumidor tampoco recibe por
replay el historial del otro: su carga inicial permanece en el repository de mensajes.

Agregar `ServerInterestController` y método de transporte para `server.watch.set`:

- El ViewModel informa el servidor seleccionado o null mediante un puerto. El controlador
  distingue `desiredServerId`, `confirmedServerId` y requestId en vuelo.
- Publicar cuando el socket esté listo; en `ready` reconstruir solo el último interés deseado.
- Validar UUID/null y correlacionar `server.watch.set.ack` y `error` por requestId. No usar
  `pendingActions` por nonce ni cambiar el tratamiento de `ack` de mensajes.
- Timeout inicial diez segundos, inyectable; un ack tardío de un interés anterior no
  reemplaza el interés confirmado del nuevo. Un fallo deja el interés sin confirmar.
- No asumir que cancelar una promesa deshace el interés de MS. Tras cambios rápidos,
  enviar el último destino y esperar su propia confirmación.
- Un fallo de una selección explícita muestra un toast acotado, como se acordó para
  suscripciones. Un aviso desconocido y un fallo de refresco automático no muestran toast.
- El proceso periódico vuelve a intentar el interés deseado no confirmado cada cinco minutos,
  sin emitir el mismo toast repetidamente. Separar esa política de las TNs para que un
  refresco exitoso de imagen no postergue el reintento de suscripción.
- `watch.refresh` sigue actualizando observación de canales. No equivale a observar un servidor.

## 6. Ubicaciones propuestas

| Ubicación | Cambios previstos |
|---|---|
| `features/server/data/MessagingSocket.ts` | Conserva el protocolo existente. El registro por canal ahora admite varios oyentes con bajas independientes. |
| `shared/realtime/data/ReactiveMessagingSocket.ts` | Wrapper reactivo y propietario del cliente compartido: frames sin replay, estado observable y aislamiento por generación. |
| `shared/realtime/RealtimeProvider.tsx` | Inyecta a las rutas el mismo transporte del wrapper; crea y dispone runtimes mediante la factory del composition root. |
| `shared/realtime/model/RealtimeEventSource.ts` | Contrato de fuente reactiva independiente de React y de comandos de negocio. |
| `shared/realtime/model/` | Interfaces de eventos, comandos, handler, contexto y resultados. |
| `shared/realtime/application/` | Registro, factory, ejecutor, controlador periódico e intereses. |
| `shared/realtime/data/` | Handler de thumbnail con Zod y adaptadores de lifecycle/scheduler. |
| `shared/realtime/RealtimeProvider.tsx` | Contexto React del runtime compuesto; sin HTTP propio. |
| `features/profile/model/` y `data/` | Puerto y adaptador de refresco exclusivo de TN; integración con catálogo y revisiones actuales. |
| `shared/cache/` | Recursos separados de perfil, avatar y TN; TN sin metadata, cuotas/LRU, migración y URI versionada. Reutilizar almacenamiento web/native. |
| `shared/profile/` | Proyecciones de TN y registro de intereses por consumidores; conservar el perfil completo. |
| `src/app/_layout.tsx`, `home.tsx` y ajustes | Composición única e inyección; eliminar construcciones de socket reemplazadas. |
| `features/home/viewmodel/` | Informar servidor deseado al controlador mediante su contrato. |

Los nombres son precisos para guiar la implementación; no crear todos los archivos por
adelantado. Cada módulo nuevo debe tener un consumidor real además de sus tests. No
migrar toda la feature server, ni introducir otra dependencia o store global genérico.

## 7. Secuencia de implementación recuperable

### F0. Estado inicial y contratos

- [x] Inspeccionar arquitectura, socket, composición, catálogo, caché y proyecciones.
- [x] Registrar evaluación y plan sin implementar funcionalidad.
- [ ] Incorporar el contrato del frame y eventos internos; documentar la separación
  entre notificaciones automáticas y respuestas a acciones explícitas.
- [ ] Registrar tests de regresión de mensajes, DMs, actividad, reconexión y perfil propio.
- [x] Coordinar uploadId entre US, MS y frontend. El frontend exige el campo.
  El ID identifica la carga de origen.

**Cierre:** tipos y límites definidos; ningún comando nuevo ejecutándose todavía.

### F1. Fuente reactiva y propietario del socket

**Alcance:** wrapper separado y una conexión compartida de sesión. Se autorizó completar
la migración después de versionar la infraestructura aislada. El chat conserva su protocolo;
se adaptó únicamente el registro de oyentes por canal y la composición de sus consumidores.

- [x] Crear `RealtimeEventSource` y `ReactiveMessagingSocket` fuera del transporte heredado.
- [x] Exponer frames sin replay y estado con último valor; validar JSON y excluir callbacks
  de conexiones anteriores. Cada observador tiene su propia baja.
- [x] Mantener/reconectar el transporte sin canales abiertos; cierre definitivo, finalización
  de streams, cancelación de backoff y refresh de token tardío verificados.
- [x] Componer `RealtimeProvider` en el layout autenticado mediante una factory inyectada.
  Las rutas consumen su mismo MessagingSocket y no lo cierran al desmontar.
- [x] Admitir varios oyentes por canal, una suscripción remota por interés local compartido,
  baja independiente/idempotente y cursor mayor conservado para reconexión.
- [x] Probar desmontaje de una vista conservando la otra, cambio de sesión, factory nueva
  y montaje/desmontaje bajo React StrictMode. Siempre queda un solo transporte activo.

**Verificación:** 161 suites y 1.273 tests exitosos; typecheck, lint y exportación web
estática correctos. El provider usa Signals, sin useSyncExternalStore directo. Los tests
cubren provider, wrapper, registro de canal y logout. La navegación se simula montando y
desmontando consumidores de Home y ajustes; la verificación manual con Expo y gateway
real continúa en F6. No se agrega ningún handler ni refresh de TN.


### F2. Comandos, factory y ejecutor

**Alcance actual:** infraestructura, handler y comando de TN. F3 conectará la operación de datos.

- [x] Definir interfaces de entrada, comando, handler, contexto de sesión y resultado.
- [x] Registrar handlers por `(origin, type)`; rechazar duplicados y separar eventos de
  socket, timer y lifecycle. El payload recibido no puede elegir su origen.
- [x] Implementar factory que valida la forma del frame y delega la validación específica
  al handler. El handler construye el comando; la factory no ejecuta efectos.
- [x] Implementar ejecutor con concurrencia cuatro configurable entre claves y una sola
  ejecución por clave. La política `coalesce` conserva una intención pendiente actualizada;
  `fifo` conserva cada comando y su orden dentro de la clave.
- [x] Agrupar comandos coalescibles con 250 ms de silencio y espera máxima de 1.000 ms
  desde la primera intención pendiente, configurable. Probar independencia entre claves
  y continuidad bajo tráfico sostenido. El máximo determina cuándo queda elegible el
  comando; no garantiza inicio si están ocupados los cupos o la misma clave.
- [x] Admitir prioridad numérica entre comandos elegibles de claves distintas; mayor valor
  primero, antigüedad como desempate. No interrumpir ejecuciones ni reordenar una FIFO.
- [x] Publicar resultados `success`, `failed` y `cancelled` por observable sin replay.
  No propagar errores crudos al usuario; un fallo no detiene los comandos siguientes.
- [x] Cancelar timers y pendientes, abortar la señal y completar resultados al disponer
  la sesión. Probar que resultados tardíos no publican escrituras mediante el guard.
- [x] Conectar fuente, factory y ejecutor mediante `RealtimeCommandPipeline`; componerlo
  en el layout e inyectarlo al provider. Desuscribir y disponer antes de cerrar transporte.
- [x] Probar socket fake, parser, comando y Store juntos con handlers exclusivos de tests.
  Verificar tipos desconocidos, payload inválido, aislamiento de origen y logout en vuelo.
- [x] Implementar y registrar el handler de TN y su comando sin React. El comando
  agrupa por username y delega al puerto tipado con el guard de sesión.
- [x] Conectar el puerto de TN de F3 en la composición de sesión.
- [x] Compartir cuatro cupos de trabajo por usuario entre resúmenes del catálogo y
  refrescos de TN. Las aperturas del perfil completo mantienen su flujo interactivo.

**Uso del contexto:** `RealtimeCommandContext` ofrece reloj y sesión. Su factory admite un
subtipo con los puertos concretos del flujo; no usar un contenedor de servicios sin tipos.
Un comando asíncrono pasa `session.signal` al adaptador que admita cancelación y realiza
la publicación síncrona final mediante `session.commit(() => store.pushValue(...))` después de
cada espera. El guard rechaza la escritura si terminó la sesión. No revierte efectos que
un comando haya realizado directamente ni cancela por fuerza una promesa que ignore la señal.

**Composición actual:** `RealtimeProvider` expone `commands` como puerto de dispatch y
resultados, sin ceder a sus consumidores el cierre del pipeline. El layout crea registro,
factory, ejecutor y pipeline. La factory de pipeline es opcional para consumidores que
solo inyectan transporte. El runtime de producción registra `thumbnail-refresh` bajo el origen socket. El
contexto de sesión inyecta el puerto `thumbnails` del repositorio de perfiles públicos.
El scheduler de F2 solo programa agrupación; no implementa reconciliación periódica de F5.

**Verificación de F2:** 164 suites y 1.299 tests exitosos; typecheck, lint y exportación
web estática correctos. Tras desacoplar el provider mediante `RealtimeCommandRuntime`,
se repitieron typecheck, lint y las cinco suites de realtime: 41 tests exitosos. No se
agregaron dependencias. La prueba del Store usa comandos exclusivos de tests; no acredita
todavía el flujo de TN, HTTP ni persistencia de F3/F6.

**Cierre de infraestructura:** agregar un tipo requiere registrar handler y comando en
la composición, sin modificar el receptor del socket. El cierre funcional de TN sigue
pendiente; no se agregó HTTP ni escritura de caché de negocio en esta etapa.

### F3. Operación exclusiva de TN

- [x] Extraer la consulta a avatarThumbnail y la descarga al adaptador HTTP de TN.
  El repositorio de perfiles reutiliza ambas operaciones.
- [x] Conectar el adaptador al puerto de refresco y publicar la TN y el recorte en el catálogo.
- [x] Exponer lectura y refresco separado de metadata y TN, y consulta del original.
  Los resúmenes coordinan metadata y TN. La apertura agrega el original y comprueba
  la identidad de carga antes de asociar imágenes de dos respuestas distintas.
- [x] Guardar TN de usuarios fuera de pantalla sin crear metadata de perfil. Reutilizar
  la cuota y el LRU públicos, y seguir leyendo las entradas anteriores.
- [x] Descargar bytes al recibir el aviso aunque coincida el uploadId. Distinguir la
  respuesta sin imagen de un error de transporte y conservar la copia ante un fallo.
- [x] Versionar el nombre del archivo nativo en cada escritura y reutilizar el reemplazo
  de object URLs de web. Persistir solo bytes y datos de presentación.
- [x] Publicar en el catálogo y proyectar la TN propia y de terceros.
- [x] Verificar que el refresco de metadata conserva bytes y recorte de TN y que la
  consulta del original usa exclusivamente su endpoint.

**Cierre:** un thumbnail-refresh actualiza TN visible sin recargar el resto del perfil.

### F4. Observación efectiva del servidor

- [x] Implementar envío y correlación por requestId, interés deseado/confirmado y timeout.
- [x] Informar selección/null desde Home con el estado del ViewModel y restaurar tras ready.
- [x] Mostrar toast para el fallo de una selección explícita y exponer reintento silencioso para F5.
- [x] Probar cambio rápido, ack de otro destino, error tardío, timeout, reconexión y salida por null.
- [x] Confirmar manualmente que el flujo actualiza la TN en la vista.
- [x] Confirmar el refresco en perfiles, mensajes y vista previa de voz.
- [x] Verificar recepción entre observadores autorizados y retiro de interés en el
  stack aislado. Home publica null al volver a Inicio.
- [ ] Repetir el recorrido con dos cuentas en el entorno desplegado durante F6.

**Cierre:** MS confirma el servidor elegido y los avisos de terceros llegan al pipeline.

### F5. Reconciliación y periodización

- [x] Implementar PeriodicEventDispatcher con scheduler inyectado, cinco minutos por
  defecto y un segundo de mínimo. Usarlo para reintentar el interés sin confirmar.
- [x] Registrar el perfil propio y las TN usadas por listas, mensajes, voz y perfiles
  abiertos. Conservar referencias y vencimientos por usuario.
- [x] Renovar el plazo de la TN tras una consulta exitosa. Programar el próximo
  intento ante fallos y mantener el período de server watch por separado.
- [x] Reconciliar al reconectar y recuperar vencimientos al volver a primer plano.
  Pausar los timers en segundo plano y procesar cada TN pendiente una vez al volver.
- [x] Probar cancelación del timeout anterior, vencimientos independientes, fallos y logout.

**Cierre:** perder un aviso no obliga a refresh manual y una ráfaga no acumula un GET por frame.

### F6. Validación y documentación

- [x] Ejecutar `npm run typecheck`, `npm run lint` y `npm run test`.
- [x] Ejecutar `npm run build:static` por el cambio de composición/routing y resolución de plataforma.
- [x] Probar socket, runtime, ejecutor, repositorio, caché y vista con HTTP simulado.
  Omitir un aviso y confirmar que el vencimiento recupera y muestra la TN vigente.
- [x] Repetir los seis casos de WebSocket y broker en el stack aislado de Messaging.
- [ ] Probar MS real detrás del gateway: dueño, miembro observador, tercero excluido,
  reconexión, fallo de interés y aviso perdido recuperado por reconciliación.
- [ ] Verificar manualmente web y Expo/mobile: descarga, persistencia y cambio visible de TN.
- [x] Documentar el flujo de reconciliación y añadir el procedimiento de verificación.

**Cierre:** TN propia y de terceros se actualizan en caché por aviso, estén visibles o no.
Los recursos relevantes se reconcilian periódicamente, con errores automáticos silenciosos.

### Prueba con dos cuentas en el entorno desplegado

Usar dos cuentas de prueba, A y B, con un DM existente y un servidor en común.
Mantener abiertas las herramientas de red de B para distinguir el frame
`thumbnail-refresh`, la consulta `GET /api/v1/users/profiles/<username>/avatar/thumbnail`
y la descarga de la imagen. Registrar estado y tiempos sin guardar tokens ni URLs firmadas.

1. Con B observando el servidor compartido, cambiar la imagen de A. Esperar la
   confirmación de la miniatura. A debe ver su TN por el aviso directo y B debe
   verla en la vista abierta por el aviso del servidor.
2. Llevar B a Inicio y dejar abierto el DM con A. Confirmar el ack de
   `server.watch.set` con `serverId: null`. Cambiar otra vez la foto de A y dejar
   la vista de B intacta. B debe seguir mostrando la TN anterior hasta que
   consulte por su vencimiento. Verificar la consulta de TN, la descarga y el
   cambio visible sin recargar, dentro de un período después de que la TN esté
   disponible. B no debe recibir el frame de ese cambio.
3. Repetir con la conexión de B interrumpida durante otro cambio y restablecerla
   cuando la TN nueva este disponible. Verificar que un nuevo `ready` provoca
   la consulta y que la vista muestra la TN vigente.
4. En web y Expo, verificar que al reabrir la vista se puede mostrar la copia
   local mientras llega la respuesta. Confirmar que cambiar de cuenta detiene
   los timers de la sesión anterior y que la app no reproduce ticks perdidos.

La prueba automatizada del frontend usa socket y HTTP simulados y caché en memoria.
El stack aislado de Messaging cubre audiencias y topología con WebSockets reales.
Las comprobaciones anteriores validan aparte el gateway y el almacenamiento del dispositivo.

## 8. Casos de aceptación mínimos

1. JSON inválido, null, arrays, tipo desconocido y username inválido: cero comando y cero toast.
2. Frame válido: un comando lógico para la clave del usuario y el resto del protocolo intacto.
3. Error HTTP automático: stream sigue vivo, sin toast y con la imagen previa conservada.
4. Varias TNs distintas: hasta cuatro trabajos remotos; una TN lenta no bloquea las otras.
5. Avisos duplicados antes de ejecutar: se agrupan. Aviso en vuelo: a lo sumo un segundo
   intento pendiente que consulta después del primero y observa el cambio posterior.
6. Comando de TN: ningún GET de perfil ni avatar original, y ninguna invalidación de listas.
7. TN propia: footer/fila propia actualizados sin alterar el perfil completo ni una edición abierta.
8. Mismo uploadId con aviso explícito: bytes y URI pueden renovarse. Revisión antigua no restaura otra TN.
9. Sin aviso: el vencimiento predeterminado de cinco minutos provoca reconciliación de
   recursos relevantes. Otra tarea puede usar un segundo; un período inferior se rechaza.
10. Tráfico continuo de A: B sigue refrescándose. Reset de A cancela su plazo anterior solamente.
11. Background prolongado: un único ciclo al volver, sin reproducir cada tick perdido.
12. Logout/login durante una descarga: ningún resultado del runtime anterior se publica en el nuevo.
13. Solo notificaciones: hay conexión y reconexión aunque no esté abierto ningún canal.
14. Dos vistas del mismo canal: cerrar una no desuscribe la otra; se conserva afterSeq correcto.
15. Cambio rápido A→B: un ack/error de A no confirma B ni produce restauración de A al reconectar.
16. Frame channel-refresh: no ejecuta un comando funcional en esta entrega.
17. Aviso de usuario sin perfil local o fuera de pantalla: se obtiene y guarda TN, sin GET
    de perfil/avatar original, respetando desalojo y sin inventar metadata.
18. Invalidar metadata, avatar o TN afecta solo ese recurso; una respuesta de alias no borra
    TN y una consulta de TN no reemplaza el original. Las proyecciones combinan lo disponible.
19. Ante un uploadId atrasado prevalece el recurso vigente del endpoint. Se descartan
    avisos sin uploadId. La descarga usa la URL firmada del endpoint.

## 9. Agregar otro evento después de esta implementación

1. Acordar frame, semántica, destinatarios y recuperación con MS. Una notificación no concede permisos.
2. Agregar schema, tipo y handler que construye un comando; registrar `(origin, type)` en la composición.
3. Definir clave y política de agrupación. No aplicar coalescencia de invalidaciones a una acción
   cuyos efectos individuales deban conservarse.
4. Implementar el efecto mediante puertos de datos inyectados en un contexto tipado. Pasar
   `session.signal` al I/O cancelable y publicar en el store canónico con `session.commit`
   después de cada await; omitir escrituras si la sesión ya terminó.
5. Si requiere reconciliación, registrar recurso, período y éxito que reinicia su vencimiento.
6. Probar frame válido/inválido, destinatarios, fallo silencioso, concurrencia y cuenta cambiada.
7. No tocar el switch del socket para cada nueva notificación. Migrar handlers de chat existentes
   solo en otra tarea y conservando sus propias reglas de ack, nonce, historial y cursor.
