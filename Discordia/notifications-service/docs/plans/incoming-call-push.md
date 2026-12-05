# SCRUM-398 — Push de llamada privada entrante

[Ticket de Jira](https://discord-orbs.atlassian.net/browse/SCRUM-398)

Voice Service publica `voice.calls.call-updated.v1` y Messaging Service lo
reenvía por WebSocket. El cliente muestra el modal cuando detecta una llamada
entrante. NS agregará un envío push al destinatario mientras la llamada pueda
atenderse. El flujo de WebSocket seguirá a cargo del aviso dentro de la app.

## Evaluación de las acciones

Expo admite categorías de notificación con acciones en Android e iOS. El cliente
puede registrar la categoría y NS indicar su `categoryId` en el aviso. En web,
el service worker puede declarar acciones de la notificación persistente y leer
cuál se tocó. El navegador y el sistema deciden si las muestran.

**Unirse** y **Rechazar** son viables como acciones que abren o enfocan
Discordia. El cliente ya implementa aceptar y rechazar una llamada por ID.
El trabajo adicional consiste en redirigir la interacción al flujo correcto,
restaurar la sesión si se abrió la app desde cero, verificar el destinatario
y consultar si la llamada sigue sonando. Si el navegador requiere un gesto
adicional para iniciar audio o micrófono, el modal permite continuar.
En clientes sin botones, tocar el aviso abre el mismo modal con ambas opciones.

La lógica de aceptar o rechazar se ejecuta dentro del cliente autenticado.
Resolver el rechazo íntegramente en segundo plano implicaría manejar sesión
y ejecución en background por plataforma. Este incremento usa el flujo de
primer plano y los endpoints existentes.

[Categorías y respuestas de Expo](https://docs.expo.dev/versions/latest/sdk/notifications/)
· [Payload de Expo](https://docs.expo.dev/push-notifications/sending-notifications/#message-request-format)
· [Acciones de notificaciones web](https://developer.mozilla.org/en-US/docs/Web/API/Notification/actions)

## F1 — Evento de llamada y contrato

- [x] Definir entre Voice Service y NS un evento versionado de inicio de
  timbrado. Publicarlo después de confirmar la transición inicial a `RINGING`.
  Incluir identidad del evento, `callId`, destinatario, datos mínimos de quien
  llama y vencimiento. Revisar cómo recuperar el despacho si falla la publicación
  después del commit. Documentar el contrato en AsyncAPI antes de declarar la
  topología.
- [x] Probar el contenido del evento y la emisión al crear la llamada, incluidas
  solicitudes repetidas y cambios posteriores a atendida, rechazada o terminada.
  Cubrir la continuidad del evento de WebSocket existente.

El [contrato AsyncAPI](../asyncapi-incoming-call-push.yaml) usa
`voice.push.call-ringing.v1` en el exchange topic existente de Voice. La clave
queda fuera del grupo de eventos WebSocket. Voice crea la llamada e indexa a sus
participantes atómicamente en Redis. Solo la solicitud que logra el alta publica
el inicio, con `eventId = callId` y un TTL acotado al vencimiento de 30 segundos.

Voice intenta una publicación persistente con confirmación de LavinMQ y la
repite como máximo una vez si falla mientras la llamada siga vigente. El ID se
conserva si el broker confirma tarde, por lo que NS deberá deduplicar en F2.
Una caída entre el alta y la publicación puede perder el aviso push. Esta fase
usa el reintento corto en lugar de agregar un outbox para esa ventana de timbrado.
`VOICE_CALL_PUSH_ENABLED` se habilitará cuando NS tenga su cola enlazada.

La rama de Voice parte de `chore/deploy-azure`, que contiene el flujo de
llamadas desplegado. La rama de NS parte de su `main`.

Pasaron 99 pruebas de Voice y Spotless, incluida una publicación confirmada
y recibida en LavinMQ local. Redis local confirmó que el alta rechaza una
segunda llamada que intenta ocupar a los mismos participantes.

## F2 — Entrega en NS

- [x] Consumir el evento y descartar entregas vencidas. Seleccionar las
  instalaciones del destinatario con el registro push y los filtros de
  elegibilidad existentes, incluidos pausa y revocación. Reclamar la entrega
  de forma idempotente por entorno, llamada, destinatario e instalación.
- [x] Enviar por Expo o Web Push con el identificador de llamada y los datos
  necesarios para abrirla con la cuenta correcta. Acotar la vida del aviso a
  la ventana de timbrado. Reutilizar la invalidación por generación y, si
  SCRUM-394 ya está integrado, el seguimiento de recibos de Expo.
- [x] Probar selección de instalaciones, vencimiento, concurrencia,
  reentregas y el contrato emitido por ambos transportes con proveedores
  simulados. Ejecutar integración con PostgreSQL y LavinMQ.

NS activa el consumidor con `PUSH_CALL_ENABLED=true` y enlaza
`notifications.voice.call-ringing.v1` al exchange configurado en
`VOICE_EVENTS_EXCHANGE`. Esto debe ocurrir antes de habilitar el envío en
Voice. La selección considera la cuenta destinataria, la pausa, la vida
del registro y la revocación. Los silencios de mensajes de chat conservan
su alcance.

El aviso incluye `scope: call`, `callId`, `recipientUsername`, `environment`,
`video` y `expiresAt`. Expo usa el vencimiento absoluto y la categoría
`incoming_call` desde SCRUM-405. Web Push y WNS usan el tiempo restante.
La navegación y los botones se conectan en F3.

NS registra el intento antes de contactar al proveedor, con una llave única
por entorno, llamada, destinatario e instalación. Si el proceso cae después
del reclamo, el intento puede perderse. Las reentregas conservan la
deduplicación. Los tickets aceptados por Expo pasan por el seguimiento
durable de SCRUM-394, incluido en `main`.

Pasaron 225 pruebas de NS con PostgreSQL y LavinMQ locales y 92,40 % de
cobertura. Los 10 escenarios de QA se reservan para F4. La integración
comprobó que las reentregas generan un solo intento para el destinatario
elegible y que dos reclamos concurrentes por una instalación multicuenta
tienen un único ganador.

## F3 — Abrir el aviso y manejar acciones en el frontend

- [x] Agregar un único flujo para resolver la apertura de una llamada por
  `callId`. Esperar la sesión, verificar la cuenta destinataria y consultar
  el estado de esa llamada antes de mostrar el modal o ejecutar una acción.
  Si la cuenta activa difiere, resolver la selección antes de actuar. Ante una
  llamada expirada, cortada o atendida en otro dispositivo, mostrar su estado.
- [x] En Android, registrar la categoría de Expo y manejar la respuesta al tocar el
  aviso, con la app activa o recién abierta. En web, agregar las acciones en
  el service worker cuando haya soporte y trasladar la intención a la app.
- [x] Reutilizar aceptar y rechazar del flujo actual. Ante acciones repetidas
  o concurrentes, respetar el resultado vigente del servidor. Cubrir el toque
  sin botones, la pérdida del gesto para el micrófono, la sesión aún no
  restaurada y la apertura para otra cuenta con pruebas automáticas.

En Android, Expo entrega la acción al abrir o enfocar la app. En web, una
pestaña controlada por el service worker recibe la acción sin recargarse.
Si el navegador no muestra botones o necesita abrir una pestaña, Discordia
muestra el modal vigente y pide elegir allí. La URL de entrada solo identifica
la llamada. Ninguna URL puede aceptar o rechazar una llamada por sí sola.

**Unirse** inicia con audio. En web, si no se puede confirmar el permiso del
micrófono, el modal permite seguir con un clic. Si otra cuenta está activa,
Discordia indica a cuál cambiar y comprueba que la llamada siga sonando antes
de actuar. Pasaron 2.021 pruebas del frontend, incluidas las 53 de las suites
del service worker y de llamadas. La cobertura funcional incluye el inicio
sin sesión y el cambio a la cuenta destinataria.

## F4 — Regresión y documentación

- [x] Verificar el flujo integrado con evento real de Voice Service, LavinMQ
  y proveedores push simulados. Probar recepción, expiración, deduplicación,
  selección de cuenta e interacción con el aviso WebSocket.
- [x] Ejecutar suites afectadas y documentar el comportamiento por plataforma,
  el caso de botones ausentes y los límites de entrega del proveedor.

El [escenario de QA](../qa-compose.md) inicia una llamada privada en Voice
Service y observa el evento en LavinMQ. NS genera un único intento simulado
para la instalación activa del destinatario. El escenario reentrega el evento,
envía uno vencido y comprueba que ninguna de esas publicaciones genere otro
intento. Messaging Service envía `call-refresh` a ambos participantes tanto
al iniciar como al rechazar. El escenario usa Expo simulado y el registro de
instalaciones habilitado en QA. La concurrencia multicuenta y el transporte
Web Push se cubren en las integraciones de NS.

Pasaron los 11 escenarios del Compose de QA, las 225 pruebas de NS con
PostgreSQL y LavinMQ reales (92,57 % de cobertura) y las 53 pruebas de las
suites afectadas del frontend. El Compose usó MS `main` (`5afa0cb`), SS y US
`chore/deploy-azure` (`2b12d67` y `1b5a544`), y VS en la rama de SCRUM-398
(`d72235e`).
El [registro de instalaciones](../push-installations.md#push-de-llamada-privada-entrante)
documenta el comportamiento por plataforma y el orden de habilitación.
