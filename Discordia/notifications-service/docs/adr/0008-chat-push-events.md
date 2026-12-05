# ADR 0008: Eventos de chat para notificaciones push

- Estado: propuesto.
- Alcance: F3 para DMs con proveedor simulado y F4 para canales.
- Contrato: [payload v1 de NS](../asyncapi.yaml).

## Contexto

Messaging Service (MS) ya distribuye eventos de chat a sus instancias para WebSocket.
Las notificaciones push se disparan al crear un mensaje persistido, con independencia
de los sockets conectados. Notifications Service (NS) administra las instalaciones
push (ON) y las preferencias de la cuenta. Servers Service (SS) determina membresía
y permisos de lectura.

## Arquitectura propuesta

```mermaid
flowchart LR
  subgraph service["Servicios"]
    gw["Gateway"]
    ms["Messaging Service"]
    ns["Réplicas de Notifications Service"]
    ss["Servers Service"]
  end
  subgraph async["LavinMQ"]
    topic["notifications.message.created.v1 · topic"]
    dmQueue["notifications.message.created.dm.v1"]
    serverQueue["notifications.message.created.server.v1"]
    requests["request-to.server · topic"]
    membershipQueue["server.membership.user-servers.v1"]
    audienceQueue["Cola de consulta de lectores de SS · F4"]
    events["server.events · topic"]
    logout["auth.session.revoked.v1 · fanout"]
    logoutQueue["notifications.auth.session.revoked.v1"]
  end
  subgraph datastore["Datos"]
    msDb["PostgreSQL de MS"]
    ssDb["PostgreSQL de SS"]
    nsDb["PostgreSQL de NS · ON y silencios"]
  end
  subgraph external["Salida"]
    sender["Proveedor push simulado F3 · FCM directo para Android F5 · Expo legado"]
  end
  gw -->|"API de instalaciones y silencios"| ns
  gw -.->|"Sesión revocada"| logout
  logout -.-> logoutQueue
  logoutQueue -.-> ns
  ms -->|"Persiste el mensaje"| msDb
  ms -.->|"Publica después del commit"| topic
  topic -.->|"Binding por receptor"| dmQueue
  topic -.->|"Binding por servidor"| serverQueue
  dmQueue -.->|"Consumo compartido"| ns
  serverQueue -.->|"Consumo compartido"| ns
  ns -.->|"Reconcilia bindings"| topic
  ns -.->|"Solicita membresías o lectores"| requests
  requests -.-> membershipQueue
  requests -.-> audienceQueue
  membershipQueue -.-> ss
  audienceQueue -.-> ss
  ss -->|"Membresía y permisos"| ssDb
  ss -.->|"Respuestas correlacionadas e invalidaciones"| events
  events -.->|"Bindings de control de F4"| serverQueue
  ns -->|"Instalaciones y preferencias"| nsDb
  ns -.->|"Intento por instalación elegible"| sender
```

## Publicación y enrutamiento

MS publica un evento por mensaje nuevo después de confirmar la transacción. El evento
de canal incluye su servidor y se publica una sola vez. Las ediciones, los borrados y
otros eventos del servidor quedan fuera de v1. El flujo WebSocket conserva su topología.

El exchange `topic` se llama `notifications.message.created.v1`. Las claves de
publicación son exactas. En un binding `*` coincide con un segmento.

| Ámbito | Clave publicada por MS | Binding de NS |
| --- | --- | --- |
| DM | `message.notification.dm.<recipientKey>.v1` | La misma clave por destinatario con ON activa |
| Canal | `message.notification.server.<serverId>.canal.<channelId>.v1` | `message.notification.server.<serverId>.canal.*.v1` |

MS arma sus claves actuales con `strip().lower()` y usa un exchange `direct`.
El contrato AMQP de membresías admite puntos en el username. Para el nuevo
exchange `topic`, la propuesta es calcular `recipientKey` como Base64 URL-safe
sin padding de los bytes UTF-8 del username canónico. Aplicar la misma función
a todos los usernames. Por ejemplo, `ana.lopez` se convierte en `YW5hLmxvcGV6`.
El payload conserva `recipientUsername`. NS calcula la misma clave para declarar
el binding y verificar las entregas.

Nombres propuestos para las dos colas de mensajes push de NS por entorno:

- `notifications.message.created.dm.v1`
- `notifications.message.created.server.v1`

La cola de servidores agrega bindings de control a otro exchange en F4. Las colas permanecen declaradas con cero bindings. Las réplicas de NS
consumen de las mismas colas como consumidores competidores. LavinMQ asigna cada
entrega a un consumidor disponible. MS actúa como productor en este flujo y cada
réplica publica solo para los mensajes que persiste. Ver
[bindings de LavinMQ](https://lavinmq.com/documentation/amqp-bindings) y
[consumidores competidores](https://lavinmq.com/documentation/message-ordering).

## Bindings dinámicos y audiencia

- **DM.** Agregar el binding cuando el destinatario pasa de cero a una ON activa.
  Quitar el binding cuando su última ON deja de estar activa.
- **Servidor.** Agregar el binding cuando el servidor pasa de cero a un miembro con
  alguna ON activa. Quitar el binding cuando pierde el último miembro con alguna ON
  activa. Contar cuentas distintas. La membresía viene de SS y el permiso efectivo
  de lectura se comprueba por canal al procesar el mensaje.
- El estado deseado cambia con altas, bajas explícitas, revocaciones, vencimientos y,
  en F4, cambios de membresía. NS lo calcula desde su estado compartido y SS.
  Reconciliar con LavinMQ al arrancar o reconectar y periódicamente para cubrir
  operaciones fallidas, cambios concurrentes y vencimientos sin petición HTTP.
  Coordinar cada clave entre réplicas para que la baja de una ON no quite un binding
  todavía necesario. Si SS está indisponible, conservar el último estado conocido
  de bindings hasta poder recalcularlo. Para enviar, NS necesita una entrada
  de audiencia vigente o una respuesta válida de SS.
- Los bindings reducen tráfico. Al consumir, NS valida la clave contra el payload,
  resuelve la audiencia, excluye al autor y comprueba la instalación vigente y los
  silenciados. Esto también cubre mensajes encolados antes de quitar un binding.
- El DM evalúa solo el silencio del autor en la cuenta receptora. El canal evalúa
  el servidor, el canal y el autor por destinatario. Cualquiera de los tres basta
  para omitir el push. Los silencios no cambian la membresía, los permisos de
  lectura o escritura ni el comportamiento de WebSocket.

## Consultas e invalidaciones de SS por LavinMQ

Reusar el patrón de MS de solicitudes en `request-to.server` y respuestas
correlacionadas en `server.events`. Hay dos consultas con propósitos distintos:

| Consulta | Cuándo se usa | Resultado |
| --- | --- | --- |
| Membresías por username | Reconciliar bindings al cambiar el conjunto de ON activas | IDs de servidores. Reusar el contrato `server.membership.user-servers.v1` con SS. |
| Audiencia de canal por `serverId` y `channelId` | Procesar un mensaje de canal cuando falta una entrada vigente | Usuarios con permiso efectivo de lectura. Acordar con SS un contrato nuevo con paginación. |

SS verifica que el canal pertenezca al servidor y resuelve sus permisos. NS cruza
los lectores con sus instalaciones activas y aplica los silencios de servidor,
canal y autor. La membresía sirve para administrar bindings y la audiencia de
canal sirve para autorizar el envío.

La cola de servidores también se enlaza a `server.events` para las respuestas e
invalidaciones de SS. Una respuesta correlacionada solo puede completar la
consulta vigente. Limitar la espera y la cantidad de mensajes pendientes.
Si SS falla o la consulta vence, se omite el intento sin audiencia válida.

La invalidación de permisos se aplica al alcance afectado. Se conserva la
distinción entre audiencia de canal y membresía de servidor. Los detalles
de su migración y sus respaldos están en el
[plan de push sin Redis](../plans/plan-push-sin-redis.md).

## Silencios de push

Guardar una preferencia por `(usuario, tipo, objetivo)`, con tipos `server`,
`channel` y `user`. Guardar el vencimiento absoluto en UTC en `mutedUntil`.
Una fila con vencimiento `null` representa un silencio indefinido. La ausencia
de fila o un vencimiento alcanzado equivale a desilenciado. NS calcula el
vencimiento con su reloj al recibir la solicitud. Desilenciar elimina la fila.

Propuesta de entrada HTTP `duration`: una cadena vacía (`""`) significa
indefinido. Una duración finita usa los tres componentes en orden, con dígitos
ASCII, sin espacios ni signo. Después de validar la forma, validar los límites.

| Entrada | Resultado |
| --- | --- |
| `""` | Indefinido |
| `0d0h1m` y `2d3h45m` | Válidas |
| `7d0h0m` | Máximo propuesto de 7 días totales |
| `7d0h1m`, `8d0h0m` | Superan 7 días totales |
| `0d0h0m`, `0d24h0m`, `0d0h60m`, `-1d0h0m`, `1d`, `" "` | Inválidas |

Los días admiten de 0 a 7, las horas de 0 a 23 y los minutos de 0 a 59.
La duración total finita admite de 1 minuto a 7 días. Si dos escrituras llegan
para la misma preferencia, la última que se confirma define el vencimiento.

## Payload v1 y confianza del productor

`eventId`, `messageId`, `occurredAt`, `authorUsername`, `scope` y `contentSlice`
son comunes. `scope: dm` requiere `conversationId` y `recipientUsername`.
`scope: channel` requiere `serverId` y `channelId`. La ruta AMQP usa
`server` para el ámbito `channel`. La fecha lleva zona horaria.

MS recorta el texto original a los primeros **40 puntos de código Unicode**,
sin agregar caracteres al recorte. NS admite una cadena de 0 a 40 puntos de
código y descarta el evento si falta el campo, tiene otro tipo o supera el
límite. Para un recorte vacío, se muestra un aviso genérico. Tratar el recorte
como texto plano y omitirlo de logs. La vista previa puede aparecer en la
pantalla bloqueada según la configuración del dispositivo.

El límite protege el tamaño del payload. La procedencia se controla con
credenciales AMQP separadas y permisos de publicación restringidos al
exchange para la identidad de MS. NS valida además la versión, el esquema
y la correspondencia entre clave y payload. Un publicador autorizado sigue
siendo responsable de que el contenido provenga del mensaje persistido.

## Semántica del MVP

Publicación y envío best effort. MS continúa su flujo si falla la publicación.
NS valida y hace un intento por instalación elegible en cada procesamiento.
Descarta eventos inválidos y termina el procesamiento ante fallas sin reencolar
intencionalmente el evento. La confirmación de consumo permite liberar la
entrega del broker. El MVP admite pérdidas y duplicados por fallos o
reentregas. Outbox, deduplicación persistente, leases, retries y DLQ quedan
para una decisión posterior. Esta política aplica a push. El correo y los
eventos de sesión conservan sus contratos.

## Decisiones pendientes antes de desplegar

- Confirmar con MS los nombres propuestos para las colas, la codificación de
  `recipientKey` y los permisos de publicación en el exchange acordado.
- Acordar con SS las claves y el esquema de audiencia e invalidaciones, incluida
  la paginación y el direccionamiento de las respuestas a NS.
- Definir las rutas autenticadas para listar, crear y quitar silencios.
