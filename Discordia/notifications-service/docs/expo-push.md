# Envío móvil por Expo

NS conserva la selección de instalaciones, audiencia y silencios de F3 y F4.
Expo es el proveedor predeterminado. `PUSH_DM_SIMULATION_ENABLED` y
`PUSH_CHANNEL_SIMULATION_ENABLED` seleccionan los ámbitos que consume NS.
En entornos de prueba, `PUSH_EXPO_ENABLED=false` usa el simulador.

Para el primer smoke test, desactivar el ámbito de canales, usar una cuenta de prueba y
registrar el `ExpoPushToken` de un build de la app asociado al proyecto Expo.
El proyecto necesita las credenciales de FCM v1 para Android o de APNs para iOS.
Si el proyecto exige autenticación de envío, configurar `EXPO_ACCESS_TOKEN`
mediante Secret Manager. Este token autentica NS ante Expo. El token de cada
instalación indica a qué dispositivo enviar.

## Contrato inicial

NS publica por HTTPS un aviso por instalación. `data` lleva `version: 1`,
`messageId` y `scope`. En DM incluye `conversationId`. En canal incluye
`serverId` y `channelId`. La app puede usar estos datos para navegar al abrir
el aviso.

Para asociaciones multicuenta, `data.version` es `2`. Incluye
`recipientUsername` y `environment`, y admite `recipientAlias` si el alias
público está disponible. NS incluye el destinatario en el título de Expo para
que el sistema pueda mostrarlo en segundo plano. Cada cuenta elegible recibe
su propio aviso aunque comparta el token con otra.

La espera total de cada intento está acotada por
`EXPO_PUSH_TIMEOUT_SECONDS` (5 s). `EXPO_PUSH_CONCURRENCY` limita las
peticiones simultáneas por instancia de NS (4). El adaptador hace un intento
y clasifica fallos de transporte, HTTP y rechazo por ticket. El log
`push.expo.accepted` registra el ID del mensaje y el ticket. Un ticket
exitoso confirma aceptación por Expo. El recibo de Expo informa el resultado
del intento hacia FCM o APNs. Confirmar la recepción observando el dispositivo.

Un ticket `DeviceNotRegistered` invalida la generación usada en el intento.
Un ticket aceptado se registra en PostgreSQL con la generación del destino y
la próxima fecha de consulta. El procesamiento del recibo puede invalidar
esa generación, incluso después de un reinicio.

NS publica un evento interno en LavinMQ después de guardar el ticket. Las
colas de espera programan la primera consulta a los 15 minutos. La réplica
que recibe el evento reclama la tarea y consulta `getReceipts` por HTTPS.
Ante un recibo ausente o un error transitorio, espera 30, 60, 60 y 60 minutos
entre intentos. Al agotar el quinto intento, registra una advertencia.

El respaldo intenta recuperar trabajo pendiente al arrancar y a las 00:00
y 12:00 UTC. `EXPO_RECEIPT_RECOVERY_ENABLED=false` desactiva ese barrido.
Si falla un barrido, el worker vuelve a intentarlo con esperas de 2 a 10 minutos.
El evento sigue siendo elegible para reentrega mientras su tarea esté
vigente. Cada consulta requiere un reclamo y está sujeta al límite de cinco
intentos y a las 24 horas de retención de Expo.

[Contrato del evento interno](asyncapi-expo-receipts.yaml) ·
[Plan de SCRUM-394](plans/expo-device-not-registered-receipts.md).

[Envío y recibos de Expo](https://docs.expo.dev/push-notifications/sending-notifications/)

### Diagnóstico de recibos

| Evento de log | Qué indica |
| --- | --- |
| `push.expo.accepted` | Expo aceptó el envío. Correlaciona el mensaje con el ticket. |
| `push.expo.receipt_persistence_failed` | NS no pudo guardar el ticket aceptado. Correlacionar por `message_id`. |
| `push.expo.receipt_dispatch_failed` | No se pudo confirmar el despacho al broker. La tarea durable puede recuperarse en el respaldo. |
| `push.expo.receipt_event_interrupted` | Falló el procesamiento de un evento interno. LavinMQ puede volver a entregarlo. |
| `push.expo.receipt_recovery_failed` | Falló una ronda del respaldo. El worker reintenta la ronda con espera acotada. |
| `push.expo.receipt_attempts_exhausted` | Se agotaron las consultas del ticket. Correlacionar por `task_id` y revisar el motivo. |

La aceptación externa y la escritura en PostgreSQL ocurren por separado. Si NS se
interrumpe en ese intervalo, Expo puede haber aceptado la notificación y el respaldo
puede carecer de una tarea que recuperar. El seguimiento de recibos conserva el
envío original y solo vuelve a intentar la consulta. Un recibo vencido o ausente
deja el destino activo hasta otro resultado que justifique invalidarlo.

La integración de recibos usa PostgreSQL y LavinMQ aislados con
`NS_TEST_POSTGRES_URL` y `NS_TEST_LAVINMQ_URL`. El proveedor HTTP se simula para
controlar las respuestas. Las pruebas acortan el TTL del broker y usan un reloj
controlado para comprobar reintentos, duplicados y recuperación tras un reinicio.

## Vista previa del mensaje

NS incluye siempre en `body` el `contentSlice` de hasta 40 puntos de código
Unicode recibido de MS. Si el recorte está vacío o solo contiene espacios en
blanco, el cuerpo dice «Tenés un mensaje nuevo.».

- **Móvil.** Expo entrega el `body` que muestra el sistema con la app en segundo
  plano o cerrada. Verificar en un teléfono con una instalación registrada.
- **Web.** El navegador muestra el `body` del payload mediante el service worker.
  El cliente de Discordia ya pasa ese campo a `showNotification`. Verificar
  con una suscripción registrada y la pestaña cerrada.

### Pantalla bloqueada

El teléfono decide si muestra el texto que recibe. En Android, buscar
**Notificaciones en la pantalla de bloqueo** en Ajustes y habilitar que se
muestre el contenido. Revisar también el canal de notificaciones de Discordia.
Los nombres de las opciones cambian según el fabricante.
En un iPhone con la app registrada, habilitar **Pantalla bloqueada** y elegir
**Mostrar previsualizaciones → Siempre** en los ajustes de notificaciones de
Discordia para ver el texto antes de desbloquear. **Si está desbloqueado**
reserva la vista previa hasta que el teléfono autentique al usuario.

En el entorno de prueba, bloquear el teléfono antes de enviar un DM y un
mensaje de canal con texto sintético. Confirmar que el recorte se ve con los
ajustes que permiten mostrarlo. Repetir con el contenido oculto en la pantalla
bloqueada y comprobar que aparece al desbloquear. Verificar también la
navegación al tocar el aviso, un mensaje con solo adjunto y un recorte vacío
(puede requerir un evento de prueba si MS publica una etiqueta para el adjunto).
