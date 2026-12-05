# Registro de instalaciones push

NS registra instalaciones por HTTP y conserva el consumidor de correo en el mismo
proceso. FastAPI publica el contrato en `/openapi.json` y Swagger UI en `/docs`.
En Cloud Run, ambas rutas quedan detrás de IAM.

## Registro multicuenta JIRA-384

El contrato del selector usa dos recursos bajo `/api/v1/notifications`.
`destinationId` es el UUID físico estable del cliente. GW valida el JWT de la
cuenta activa y deriva `X-Discordia-Installation-Id` del claim firmado de una
sesión vinculada. El filtro elimina cualquier valor enviado por el cliente.
NS interpreta ese UUID junto al username y el `sid` sobre el canal de servicio
de F6. El UUID físico, token push y ETag por sí solos no acreditan titularidad.

| Método y ruta | Resultado |
| --- | --- |
| `GET /destinations/{destinationId}` | `204` y ETag de la generación. La respuesta no incluye el token. |
| `PUT /destinations/{destinationId}` | Registra un destino nuevo con el mismo cuerpo que el legado y devuelve `204` y su ETag. Repetir el token actual conserva la generación. Cambiar el token requiere `If-Match` de la generación. La plataforma y el proveedor se fijan al crear el destino. |
| `GET /destinations/{destinationId}/association` | `200`, `expiresAt`, `paused`, `active` y ETag de la cuenta actual. |
| `PUT /destinations/{destinationId}/association` | Alta o renovación sin cuerpo. Devuelve el mismo formato que GET. Para renovar o cambiar de `sid` se usa el ETag de la asociación. La renovación anticipada con el mismo `sid` devuelve el estado actual mientras falte más de un día. |
| `PATCH /destinations/{destinationId}/association` | Actualiza `paused` con `If-Match`. Devuelve `204` y su ETag. La pausa no cambia el vencimiento. |
| `DELETE /destinations/{destinationId}/association` | Retira el vínculo del `sid` con `If-Match` y devuelve `204`. Repetir el retiro con el mismo `sid` conserva el resultado. |

Al confirmar una sesión de cuenta, el cliente puede releer su asociación y
enviar `PUT` con el ETag para que NS registre el `sid` vigente. Si el `sid`
sigue siendo el mismo y el lease está fresco, este pedido es idempotente.
Ante un `412` de transporte, el cliente debe volver a leer la suscripción de la
plataforma y la generación antes de hacer otro intento.

Todos los éxitos llevan `Cache-Control: no-store`. `active` indica si el
destino y el lease son utilizables. La pausa se consulta por separado. Un
destino ajeno o vínculo propio ausente devuelve `404` en lectura. El registro
devuelve `409` ante un conflicto de destino y `412` para una escritura que
requiere una versión vigente. `PATCH` y `DELETE` devuelven `428` si falta
`If-Match`. Sin instalación acreditada, la API nueva devuelve `401`.

### Corte con reinstalación de push en un entorno de prueba

Las suscripciones históricas del entorno de prueba se pueden descartar.
La migración 020 instala una función de corte explícita. El arranque aplica
la migración sin ejecutar la limpieza. Antes de invocarla, desplegar todas
las réplicas de NS con la migración y el bloqueo de escrituras legadas y
verificar que GW emita la identidad de instalación.

```sql
SELECT push_reset_legacy_and_enable_multicuenta('staging');
```

Usar el valor de `ENVIRONMENT` del entorno de prueba. La operación devuelve
cuántos registros legados retiró. Limpia en una transacción los registros
push legados y sus copias no adoptadas en ese entorno y habilita la API
multicuenta. Conserva las preferencias de silencio y las sesiones de GW.
Una segunda ejecución conserva las asociaciones ya creadas. Las escrituras
legadas reciben `410` en el entorno activado. Los otros entornos siguen
operando con el contrato legado. La API nueva responde `503` hasta el corte.

Habilitar en el cliente `EXPO_PUBLIC_ACCOUNT_PUSH_ENABLED=true` junto con el
selector y el push de la plataforma. Volver a abrir la app con las cuentas
vinculadas. El cliente registra las asociaciones al seleccionar cada cuenta
y puede reutilizar la suscripción del navegador o el token de Expo.
F3 cubre la identificación del destinatario en la entrega real.

## Autenticación y entorno

El cliente envía su JWT en `Authorization: Bearer` al Gateway oficial en Azure.
GW autentica al usuario, comprueba la revocación y rechaza antes del proxy si
la sesión es inválida o no puede comprobarla. NS no repite esa autenticación
ni consulta Redis. El Gateway de GCP se conserva como respaldo de migración.

El filtro de GW elimina `Authorization`, `X-Serverless-Authorization`,
`X-Discordia-Username` y `X-Discordia-Session-Id` del request saliente antes de
reconstruir la identidad. Nunca usa los headers de usuario aportados por el cliente.
Desde el principal autenticado agrega:

- `X-Discordia-Username`: username canónico de `sub`, de 3 a 22 caracteres
  `[a-z0-9._-]`.
- `X-Discordia-Session-Id`: `sid` como UUID canónico.
- `X-Serverless-Authorization: Bearer <ID token de Google>` cuando IAM está
  habilitado, con audiencia de NS. Cloud Run autentica el servicio llamante.

NS exige exactamente un valor válido de username y SID; si falta o está
malformado devuelve 401 sin delegar al registro. Usa esa identidad para autorizar
titularidad y sesión del recurso. El entorno sale exclusivamente de `ENVIRONMENT`.
No hay credencial adicional de usuario ni configuración `JWT_SECRET`,
`JWT_ISSUER` o `REDIS_URL` en NS. Se conservan paths, métodos, `If-Match`,
`ETag` y errores de dominio. OpenAPI conserva el esquema Bearer del contrato
público para que Swagger envíe el JWT a GW; esa declaración no agrega una
validación de JWT dentro de NS.

Este contrato confía en el límite de servicio: los headers no prueban por sí
solos que la llamada proviene de GW. La exclusividad de invocación debe resolverse
antes del despliegue; los ajustes IAM y las pruebas de seguridad de invocación
quedaron diferidos por el usuario. Ver [auditoría y pendientes](gateway-access-audit.md)
y [autenticación de Cloud Run](https://docs.cloud.google.com/run/docs/authenticating/service-to-service).

## Alta, renovación y baja

- `PUT /api/v1/notifications/installations/{installationId}` recibe `platform`, `token` y el campo
  opcional `provider`. Android/iOS usan `provider: "expo"`; web usa `platform: "web"`,
  `provider: "webpush"` y serializa la suscripción Push API en `token`. Un registro con
  `provider: "fcm"` devuelve 422. La API admite hasta 2048 caracteres. El ID es un UUID
  aleatorio estable por instalación. El alta inicial omite `If-Match`. Una
  repetición de una asociación vigente y sin cambios conserva la versión. Para
  renovar cuando reste un día o menos, enviar el `ETag` vigente en `If-Match`.
- Para rotar el token o asociar la instalación a otra sesión, enviar el
  `ETag` vigente en `If-Match`. Conservar el valor opaco entre sesiones en esa
  instalación. El servidor devuelve 204 y el `ETag` vigente. Un token activo
  en otra instalación del mismo entorno produce 409. Una versión anterior que
  intenta modificar la asociación produce 412.
- `DELETE /api/v1/notifications/installations/{installationId}` requiere
  `If-Match` y la sesión dueña de la asociación. Responde 204 con el nuevo
  `ETag`. Repetir una baja sobre esa misma asociación conserva el resultado.
  Para volver a activar la instalación se utiliza el `ETag` de la baja.
- La vigencia del registro se renueva con un `PUT` autenticado.
  `PUSH_INSTALLATION_TTL_DAYS` controla el plazo y vale 15 por defecto. El
  vencimiento permite liberar el token al registrarlo desde otra instalación y
  cambia la versión del registro anterior. Los tokens quedan fuera de
  respuestas, errores de validación y parámetros registrados por SQLAlchemy.

El registro Web Push admite destinos HTTPS de FCM, Mozilla, Apple y Microsoft WNS en el puerto
443, implícito o explícito. Para Edge en Windows, el host debe coincidir con
`wns2-<id>.notify.windows.com`, con un identificador alfanumérico. La URL de la suscripción se
conserva completa, incluida su query. Las URLs con credenciales o fuera de la lista de proveedores
se rechazan con `422`.

Las entregas web requieren `PUSH_WEB_ENABLED=true`, `WEB_PUSH_VAPID_PRIVATE_KEY` desde Secret
Manager y `WEB_PUSH_VAPID_SUBJECT`. La clave pública correspondiente se configura en la Web UI.
NS admite una clave privada PEM o raw/DER en base64url y la carga al inicializar el transporte.
El envío a WNS usa el mismo cifrado Web Push y la misma firma VAPID, con los headers
`X-WNS-Type: wns/raw` y `Content-Type: application/octet-stream` y TTL de 300 segundos.
El sender verifica la URL guardada antes de cada envío y rechaza redirecciones HTTP.
Una respuesta 404/410 del push service invalida la instalación con control de versión.

NS consume el aviso de logout `auth.session.revoked.v1` desde la cola
`notifications.auth.session.revoked.v1`. Ver el alcance y la transición a un
registro independiente en el [plan del OR](plans/plan-push-sin-redis.md#f1--or-independiente-y-pausa-explícita).

## Verificación

Desde GW, usar un JWT de prueba para registrar una instalación sintética,
rotar el token usando el `ETag` y dar de baja. Repetir con un `If-Match`
anterior para verificar el 412. En pruebas locales aisladas de NS se puede
inyectar el principal mediante las dos cabeceras internas; ese fixture no
acredita autenticación de GW ni exclusividad IAM.

La suite de integración usa `NS_TEST_POSTGRES_URL` con el esquema
`postgresql+asyncpg`. Usar una base PostgreSQL de pruebas con permisos para crear
un esquema temporal. Ejecutar `make test` con esa variable configurada.
Para la prueba fanout, configurar también `NS_TEST_LAVINMQ_URL` con un LavinMQ aislado.

## Simulación de DMs en F3

En un entorno de prueba, configurar `PUSH_DM_SIMULATION_ENABLED=true` y reiniciar NS.
Usar un vhost de LavinMQ separado por entorno. NS declara el exchange
`notifications.message.created.v1` y las colas de DMs y servidores. El flujo de
DMs usa la cola compartida. La audiencia de servidores se habilita en F4.

Registrar dos instalaciones sintéticas para una cuenta de prueba. Verificar que
el binding se haya aplicado en el broker. Publicar un DM
sintético con el esquema de [AsyncAPI](asyncapi.yaml) desde LavinMQ. Para la cuenta
`ana.lopez`, la routing key es `message.notification.dm.YW5hLmxvcGV6.v1`.
Buscar dos eventos `push.chat.simulated` con el mismo `message_id` en los logs de NS.
El simulador registra intentos y no llama a Expo.

Con el JWT de la cuenta receptora enviado a GW, usar
`/api/v1/notifications/mutes/user/{target_username}` con el username canónico del autor:

- `PUT` con `{"duration":"0d0h5m"}` silencia por cinco minutos. Una cadena vacía
  deja el silencio indefinido.
- `GET` devuelve `muted` y `mutedUntil`. El vencimiento se expresa en UTC.
- `DELETE` quita el silencio y devuelve 204.

Publicar un segundo DM de ese autor durante el silencio y comprobar que no aparezcan
intentos. Quitar el silencio y publicar otro DM. Para repetir la prueba de integración
con PostgreSQL y LavinMQ aislados, configurar `NS_TEST_POSTGRES_URL` y
`NS_TEST_LAVINMQ_URL` y ejecutar `make test`.

## Logs y seguimiento

NS escribe los eventos de aplicación como JSON de una línea. La severidad de Cloud
Logging queda en `severity` y `log.level` conserva el nivel original. Usar
`LOG_LEVEL=INFO` para hitos confirmados, `WARN` para problemas recuperables y
`ERROR` para fallos definitivos. `DEBUG` muestra decisiones como duplicados y
`TRACE` agrega diagnóstico de entrada. `LOG_LEVEL` regula los logs de NS sin
activar el detalle de los SDK.

| Buscar en `jsonPayload.event.action` | Cómo seguirlo |
|---|---|
| `push.installation.http.completed` | `request_id` del header `X-Request-Id`. El resultado registra estado HTTP y códigos seguros de validación del principal, contrato o PostgreSQL. |
| `session.revocation.applied` | `event_id` del evento publicado por Gateway. El conteo refleja las instalaciones desactivadas en la transacción. |
| `session.revocation.interrupted` | El mismo `event_id` identifica una revocación pendiente de reentrega. |
| `email.recovery.smtp_accepted` | `message_id` del comando. Confirma aceptación por SMTP y registro `SENT`. |
| `email.recovery.retry_scheduled` o `email.recovery.failed` | `message_id`, intento y tipo de error. Si el proveedor devolvió un rechazo SMTP, el adaptador registra el código numérico con el mismo ID. |

NS omite direcciones de correo, enlaces de recuperación, JWT, tokens push y mensajes
externos de excepción. La aceptación SMTP se puede cotejar con los eventos
transaccionales de Brevo para verificar la entrega al destinatario.

### Consulta de vigencia y pausa por instalación

- `GET /api/v1/notifications/installations/{installationId}` ofrece al titular
  `expiresAt`, `paused` y `active` con `ETag` y `Cache-Control: no-store`.
  `active` describe si hay un destino vigente. La selección de destinatarios
  también exige que la instalación esté sin pausa.
- `PATCH` en la misma ruta recibe `{"paused": true}` o `{"paused": false}`.
  Requiere `If-Match` y devuelve 204 con el ETag después del commit. Una pausa
  repetida converge al mismo estado. Una mutación con una versión anterior
  devuelve 412. La pausa se guarda incluso si vence el lease o rota el token.
- El registro de la misma instalación solo amplía el lease cuando resta un día
  o menos. Un cambio de sesión mantiene el plazo si todavía queda más de un día.
  Cerrar sesión activa la baja best-effort de instalaciones asociadas a ese SID.

## Push de llamada privada entrante

Voice Service publica `voice.push.call-ringing.v1` mientras la llamada está
sonando. NS consume ese evento con `PUSH_CALL_ENABLED=true`. Los dos servicios
usan el mismo `VOICE_EVENTS_EXCHANGE`, que por defecto es `voice.events`. Una
vez lista la cola de NS, habilitar `VOICE_CALL_PUSH_ENABLED=true` en Voice
Service. El aviso por WebSocket sigue llegando a través de Messaging Service.

NS envía a las instalaciones vigentes y sin pausa de la cuenta que recibe la
llamada. Cada instalación tiene un intento por llamada. Expo recibe el
vencimiento absoluto. Web Push usa el tiempo restante como TTL. La aceptación
por el proveedor indica que procesó el intento de envío. La entrega y la
presentación dependen del sistema operativo o navegador, la conectividad y los
permisos de notificaciones.

- **Android.** Expo entrega la categoría `incoming_call`. Tocar el aviso abre
  Discordia. **Unirse** o **Rechazar** abre la app y solicita esa acción con la
  sesión activa. **Unirse** inicia con audio.
- **Web.** El navegador decide si muestra los botones del aviso. Una pestaña
  controlada por el service worker recibe la acción sin recargarse. Si hace
  falta abrir una pestaña o confirmar el permiso de micrófono, Discordia
  muestra el modal de llamada para continuar.

SCRUM-405 reemplaza `incoming-call` por `incoming_call` porque Expo advierte
que los guiones pueden impedir que funcione la categoría. El APK actualizado
registra `incoming_call` al abrir la app. Distribuir ese APK antes de activar
el cambio de NS para que ambos lados usen el mismo identificador. Las versiones
anteriores pueden seguir recibiendo el aviso sin los botones.

En ambos clientes, Discordia comprueba que la llamada siga sonando y que la
cuenta activa sea la destinataria. Si otra cuenta está activa, indica a cuál
cambiar. Si la llamada ya fue atendida, rechazada o venció, informa que ya no
está disponible.

[Contrato de mensajería](asyncapi-incoming-call-push.yaml) · [Entorno QA](qa-compose.md)
