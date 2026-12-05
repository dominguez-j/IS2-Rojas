# Propuesta de notificaciones en tiempo real

Estado: propuesta. Ver el [ADR-015](adr/ADR-015_Notificaciones_Tiempo_Real.md) y el [contrato AsyncAPI](asyncapi/realtime-notifications.yaml). La [topología vigente](../README.md#eventos-y-recuperación) sigue siendo la
referencia para el código actual.

Los avisos indican al frontend qué recurso volver a consultar. El estado lo conserva el servicio
dueño y la consulta vuelve a aplicar sus permisos. Ante una desconexión o un aviso perdido, el
cliente refresca al reconectar, al retomar la vista o según el intervalo definido para ese recurso.
Puede agrupar avisos repetidos para evitar consultas redundantes.

Este flujo es best-effort y no requiere inbox, outbox ni replay al navegador. La autorización
de las consultas y la entrega de contenido en suscripciones abiertas se aplican del lado servidor.
La purga que consume `channel.deleted.v1` conserva su cola durable y su semántica propia.

## Topología propuesta

```mermaid
flowchart LR
    P["Réplicas del productor"] --> T["Topic del productor"]
    T -->|"grupo profile fijo"| Q1["Cola compartida profile"]
    T -->|"grupo presence fijo"| Q2["Cola compartida presence"]
    Q1 --> A["Messaging A"]
    Q1 --> B["Messaging B"]
    Q2 --> A
    Q2 --> B
    A -->|"Publica por audiencia"| M["Exchange direct de audiencia"]
    B -->|"Publica por audiencia"| M
    A -->|"Declara y consume su cola"| QA["Cola exclusiva A"]
    M -->|"Claves de audiencia de A"| QA
    B -->|"Declara y consume su cola"| QB["Cola exclusiva B"]
    M -->|"Claves de audiencia de B"| QB
    QA --> SA["Sockets interesados en A"]
    QB --> SB["Sockets interesados en B"]
```

| Recurso | Cardinalidad y uso |
|---|---|
| Exchange de origen | Un `topic` por productor. Sus réplicas publican en el mismo exchange. Ejemplos propuestos: `users.events` y `server.events`. |
| Cola de entrada | Una cola compartida por par productor y grupo, por ejemplo `messaging.realtime.users.profile`. Cada entrega va a un consumidor de esa cola. Las réplicas compiten por entregas y pueden procesarlas concurrentemente. Una reentrega puede repetir el trabajo. |
| Exchange por audiencia | Un exchange común para distribuir el aviso a todas las colas de instancia con interés en esa audiencia. El handler publica una vez por clave de destino. |
| Cola de audiencia | Una cola exclusiva y `auto-delete` por instancia. Sus bindings reflejan los intereses locales y la instancia entrega el frame a los sockets correspondientes. |

### Entrada por grupo

Convención propuesta: `<source>.<eventgroup>.<eventtype>.v<major>`. El grupo y el tipo
ocupan un segmento cada uno. Por ejemplo:

| Routing key publicada | Binding de grupo |
|---|---|
| `users.profile.thumbnail-updated.v1` | `users.profile.*.v1` |
| `users.profile.avatar-updated.v1` | `users.profile.*.v1` |
| `users.presence.state-changed.v1` | `users.presence.*.v1` |

El grupo es literal. El único comodín en estos bindings es el segmento completo `*` del tipo.
Cada tipo pertenece a un grupo en una versión dada. Mantener los patrones disjuntos entre colas
de entrada evita procesar dos veces un mismo aviso por topología. El broker copia una publicación
a cada **cola** que coincide, aunque todas tengan las mismas réplicas como consumidoras.

El grupo sirve para aislar procesamiento. El consumidor valida el contrato por origen, tipo y
versión, y busca su handler. El handler convierte el hecho en un aviso y elige la audiencia.
Agregar un tipo a un grupo existente requiere desplegar primero su handler, porque el binding
ya coincide. Un tipo sin handler se contabiliza y se descarta para evitar reintentos indefinidos.

### Distribución por audiencia

El conjunto de bindings de una instancia admite **tres familias**, con cero o más claves exactas
por familia. El primer interés local agrega la clave y el último la retira.

| Audiencia | Clave | Criterio local |
|---|---|---|
| Usuario | `dm.user.<username>` | Sockets autenticados del usuario. |
| Canal | UUID del canal | Sockets suscritos u observadores, según el aviso. |
| Servidor | `server.<id>` | Sockets autorizados con interés en ese servidor, según la vista o suscripción que se defina. |

Se reutiliza el exchange `direct` vigente, `messaging.events.v2`. Una publicación llega a todas las colas de instancia cuya clave de enlace coincide exactamente con la clave de publicación.

Para un grupo de canales, el handler publica una vez por canal. Un socket que coincida por varias
rutas puede recibir más de un aviso. El cliente agrupa invalidaciones por recurso. El binding
selecciona instancias y la entrega local aplica la audiencia específica del aviso.

## Planes de migración

El motivo por el que se introducen grupos de eventos en vez de simplemente lanzarlos a una misma queue es para poder **aislarlos** cuando fuere necesario. Esto puede ser por cualquier motivo, desde que un evento empiece a aparecer tanto que requiera un flujo que no detenga el procesamiento de los demás a que simplemente se quieran agrupar de forma lógica en grupos distintos.

En esta sección se establecen los planes de migración diseñados para los escenarios contemplados.

### Aislar flujos de mensajes sin cambiar contratos

Partimos de la etapa de monitorización:
1. Por cada grupo medimos la edad de la entrega más antigua, el backlog listo y sin confirmar, el tiempo que trabaja el handler y los descartes realizados. Hay que diferenciar el tiempo de procesamiento del tiempo de publicación hacia las instancias.

Con estas métricas se puede decidir cuándo un grupo está introduciendo mucha latencia.

Luego, la etapa de ejecución:
1. Si se atrasa un grupo pero, lo primero es el escalado horizontal: se aumentan sus consumidores o se le da un pool de instancias dedicado sobre la cola actual que maneja el grupo. El resto de grupos se sigue manejando en el pool principal. Ajustar la concurrencia y el prefetch de forma acotada para evitar que una réplica retenga más entregas de las que puede procesar. Se debe contar con un mecanismo de *rolback* para deshacer el pool dedicado y devolver el flujo de eventos al pool compartido.
2. Si el grupo ya debe ser dividido, primero se crean las nuevas colas y consumidores antes de que el productor use las claves del grupo nuevo. Luego actualizar el productor para que utilice la nueva separación, mientras se mantiene la cola anterior para drenar o expirar lo pendiente. Para volver atrás, restaurar las claves anteriores mientras sus bindings y consumidores sigan habilitados.

Por ejemplo, para mover `users.profile.avatar-updated.v1` a un grupo dedicado, se prepara
una cola con `users.avatar.*.v1` y luego el productor pasa a publicar
`users.avatar.avatar-updated.v1`. Durante el despliegue, cada publicación lleva una sola
clave. Las réplicas antiguas del productor siguen llegando a la cola anterior y las nuevas
llegan a la nueva. Se mantienen ambas hasta terminar el corte.

Si el productor debe conservar la clave anterior, se puede mover su ruta entre colas.
Si las dos colas coinciden con esa clave durante el corte, ambas reciben una copia. Si se
quita el enlace anterior antes de crear el nuevo y ninguna otra cola coincide, los avisos
publicados en ese intervalo se pierden. Para este flujo se pueden agrupar los avisos
duplicados y cubrir los perdidos con la consulta periódica.

### Introducir una versión incompatible

Suponiendo que queremos migrar de la versión `A` a la versión `B`.

1. Desplegar handlers compatibles con la versión `A` y la `B` en todas las réplicas que puedan tomar esa cola antes de habilitar el binding para `B`. Si la versión necesita su propio despliegue o backlog, crear una cola para `B` con su pool compatible y dejar `A` en la cola actual.
2. Actualizar el productor para que produzca `B` cuando los consumidores estén listos.
   1. Si ambas versiones represental el mismo evento para el cliente, hay convertirlas al mismo frame WebSocket para que el frontend pueda migrarse por separado.
   2. Si el frame también cambia de forma incompatible, hay que desplegar primero los clientes compatibles y agregar la negociación de la versión en la comunicación por WebSocket.
3. Todavía conservar publicación `A` como opción de rollback mientras su binding y handler estén disponibles.
4. Para retirar `A` hay verificar que los productores dejaron de usarla, quitar su binding y dejar que las entregas pendientes se procesen o expiren.

Es preciso monitorizar la cola de la versión `A` para saber cuándo fue drenada completamente y no hay operaciones en curso, y así eliminar esa cola. Luego de que fue eliminada, corresponde eliminar el handler de esa versión en las instancias.

Es posible reutilizar la misma cola de `A` para admitir también `B` y después de actualizar los productores eventualmente se drenarán los mensajes de versión `A`. Esto previene el uso de una cola, pero igualmente requiere monitorizar un conjunto de mensajes mezclados para ver cuándo se terminan los mensajes de `A`, y actualizar la binding key.

## Mensajes que no se pudieron procesar

Los avisos inválidos o que no se pueden procesar se registran y se descartan. Para este flujo
no se configuran DLQ ni DLX. Ver el [ADR-015](adr/ADR-015_Notificaciones_Tiempo_Real.md).

### Referencias

- [Exchanges y bindings en RabbitMQ](https://www.rabbitmq.com/docs/exchanges)
- [Exchanges en LavinMQ](https://lavinmq.com/documentation/amqp-exchanges)
- [Consumidores y prefetch en RabbitMQ](https://www.rabbitmq.com/docs/consumers)
