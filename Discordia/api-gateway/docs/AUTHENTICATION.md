# Autenticación del gateway

## Contrato público actual

`POST /api/v1/auth/login` recibe JSON `{"identifier":"...","password":"..."}`. `identifier` puede ser username o email. El gateway consulta a users-service según el [contrato de identidad](USER_IDENTITY_DEPENDENCY.md); no lee la base de usuarios ni verifica contraseñas localmente. Si la identidad es válida, responde `200` con access token, refresh token y sus vencimientos, además de los encabezados `Cache-Control: no-store` y `Pragma: no-cache`.

### Cliente web: refresh token en cookie HttpOnly

Si el request trae `X-Client: web`, login, `/api/v1/auth/google` y refresh devuelven el refresh token en `Set-Cookie: __session=<token>; Path=/api/v1/auth; Max-Age=<JWT_REFRESH_TTL>; HttpOnly; Secure; SameSite=Strict` y lo omiten del body. El nombre `__session` es obligatorio porque Firebase Hosting, que reenvía `/api/v1/auth/**` desde el dominio del frontend, descarta las demás cookies.

El backoffice envía `X-Client: backoffice` y recibe `__backoffice_session` con los mismos atributos. `POST /api/v1/auth/refresh` y `POST /api/v1/auth/logout` seleccionan exclusivamente la cookie correspondiente al header, por lo que la aplicación principal y el backoffice pueden mantener y cerrar sesiones distintas en el mismo navegador. Las cookies solo se leen junto con su `X-Client`, que un sitio ajeno no puede enviar sin pasar el preflight CORS (defensa CSRF junto con `SameSite=Strict`). Sin esos headers (mobile) el contrato sigue siendo por body.

`POST /api/v1/auth/google` recibe JSON `{"idToken":"<id_token de Google>"}`. El gateway no valida el token de Google: delega en users-service vía `POST /internal/identity/federated`, que verifica firma, emisor, audiencia y `email_verified`, y resuelve (crea o vincula) la cuenta. Si la identidad es válida, responde `200` con el mismo `LoginResponse` que `/api/v1/auth/login`. Un id_token inválido o un email no verificado devuelve `401` con `invalid_federated_identity`; si el proveedor externo no responde, `502` con `federated_provider_unavailable`.

Los refresh tokens basados en username y sesión usan las claves Redis `auth:v3:refresh:*` y
`auth:v3:user-refresh:*`. El valor contiene `base64url(username):sid`; el UUID de `sid`
identifica una sesión, nunca una cuenta. Los tokens anteriores no se migran y quedan
inválidos al desplegar esta versión. La revocación total consume
`UserPasswordChanged.v2` mediante `auth.sessions.revoke.v2`; el payload identifica la
cuenta con `username`.

El cliente envía después `Authorization: Bearer <accessToken>`. El gateway valida firma HS256, emisor, vencimiento y que la sesión no esté revocada antes de enrutar; conserva ese encabezado al reenviar la solicitud. Tanto el login local como Google emiten un JWT con `sub` igual al `Username` normalizado, el claim redundante `username` por compatibilidad, `iss`, `iat`, `exp`, `jti` y un `sid` distinto por sesión. Los refresh tokens son opacos; Redis usa su hash como clave y conserva username y sid como valor. Rotan en `POST /api/v1/auth/refresh`, conservando el mismo `sid`; `POST /api/v1/auth/logout` revoca el refresh token y el `sid` asociado. Otros logins del mismo usuario conservan su propio `sid` y continúan vigentes. La marca `auth:revoked-session:<sid>` vive durante el TTL del access token. Si Redis no permite comprobar la revocación, el access token se rechaza.

Una solicitud a una ruta protegida sin Bearer válido obtiene `401`; credenciales incorrectas en login, `400` con `invalid_credentials`; JSON inválido o campos obligatorios ausentes/vacíos, `400`; identidad no disponible, `502` con `identity_service_unavailable`. Login local, Google y PIN tienen por IP una reposición de 1 token/segundo y una ráfaga de 5: al agotarla devuelven `429`; si Redis falla, `500`. Refresh y logout usan otro bucket por IP, con reposición 5 y ráfaga 10. `/livez` y `/readyz` continúan públicos y sin cuota.

## Selector de cuentas por instalación

Disponible bajo `ACCOUNT_SWITCHER_ENABLED=true` en un entorno de prueba. Las
verificaciones para el corte público están en F4. El cliente envía
`X-Client: web` o `X-Client: native` en todas estas rutas y omite `Authorization`.
Web usa la cookie `__discordia_device`, `HttpOnly`, `Secure`, `SameSite=Strict`
y limitada a `/api/v1/auth/device`. En nativo la credencial se entrega una vez
en `deviceCredential` y luego se envía como `X-Discordia-Device-Session`.
El canal web requiere un header no simple y aplica el CORS de orígenes explícitos.
El canal nativo rechaza solicitudes con `Origin` y no acepta la cookie web.

| Método y ruta bajo `/api/v1/auth/device` | Resultado |
| --- | --- |
| `POST` a la ruta base | Con credencial válida, devuelve el listado de esa instalación. Sin credencial, crea un contexto vacío y entrega la cookie o `deviceCredential`. |
| `GET /accounts` | `200` con `accountLimit` y `accounts` con `username` y `sessionState` (`ready`, `reauth_required`, `removing`). |
| `POST /accounts/login`, `/accounts/google`, `/accounts/pin` | Mismo body que el login correspondiente. Para reautenticar, enviar `?expectedUsername=<username>` canónico. Devuelve `username`, `accessToken` y `expiresIn`, o el desafío 2FA para login con contraseña. |
| `POST /accounts/two-factor` | Mismo body de 2FA. Consume un desafío de esa instalación y preserva la operación de alta o reautenticación del primer paso. Devuelve los datos de sesión y los indicadores de código de recuperación. |
| `POST /accounts/{username}/refresh` | Devuelve el JWT de la cuenta elegida si su vínculo y su sesión siguen vigentes. |
| `DELETE /accounts/{username}` | `204` tras quitar el vínculo, revocar su `sid` y terminar el intento directo de publicación. Si el vínculo ya estaba ausente, `204` es idempotente. Opera sobre la instalación autenticada. |

Las respuestas llevan `Cache-Control: no-store`. `401 device_session_required`
indica credencial de instalación inválida o vencida. `401 reauth_required`
indica que la sesión de la cuenta se perdió, se revocó o venció. `403
account_identity_mismatch` indica que el login corresponde a otra cuenta.
`404 account_not_linked` indica que la cuenta elegida no pertenece a esa
instalación. `409 account_limit_reached` incluye `accountLimit`. Una cuenta
en retiro devuelve `409 account_removing` al intentar activarla. Los fallos
de PostgreSQL o Redis en el selector devuelven `503`; los errores de login y
dos factores conservan su contrato. Se reutilizan los límites por IP de login
y sesión. En el modo habilitado, `/readyz` comprueba PostgreSQL.

GW verifica PostgreSQL al emitir o refrescar y usa Redis para el JWT firmado
con `session_mode: linked_device`. Para aceptarlo exige una sesión positiva
para ese `sid` y username. El refresh extiende únicamente la sesión solicitada.
El cambio de contraseña invalida la generación Redis del username, sin borrar
los vínculos de la instalación. Las sesiones legadas conservan su validador.

El retiro guarda `removing` antes de revocar el `sid` en Redis. Durante esa
transición, alta y refresh devuelven `409 account_removing`. Si el retiro
devuelve `503`, se puede repetir el `DELETE` y el proceso de mantenimiento
también reintenta los retiros pendientes. Después de `204`, los JWT emitidos
para ese `sid` se rechazan. Las demás cuentas e instalaciones conservan su sesión.

## Publicación de la revocación de sesión

Tras confirmar la marca de revocación en Redis, Gateway publica un evento persistente
en el exchange durable fanout `auth.session.revoked.v1`. El evento JSON contiene
`event_id` (UUID), `session_id` (el `sid`, UUID) y `occurred_at` (fecha UTC en ISO 8601).
Cada servicio interesado declara y enlaza su propia cola durable. NS usa la suya para
desactivar instalaciones push. El exchange existente `notifications.commands` conserva
el contrato de entrada para cambios de contraseña. Al revocar las sesiones de una
cuenta en el flujo legado, cada `sid` produce su propio evento. En el selector,
el cambio de contraseña invalida las sesiones vinculadas en Redis.

GW espera hasta dos segundos el resultado del intento directo a LavinMQ. Con
la sesión invalidada, devuelve `204` ante confirmación, error o timeout del
broker. La confirmación acredita la publicación y su enrutamiento. El
procesamiento de NS se verifica en F4.

El logout clásico publica en modalidad best-effort y termina con el intento
directo. El retiro explícito del selector guarda el aviso en PostgreSQL en la
misma transacción que elimina el vínculo. Para ese flujo, el barrido de las
09:00 y las 21:00 de Buenos Aires recupera avisos pendientes con el mismo
`event_id`. Ver [ADR 0002 de Gateway](adr/0002-gateway-logout-event-publication.md).

## Configuración

| Variable | Uso |
| --- | --- |
| `USERS_IDENTITY_URI` | Origen HTTP/HTTPS de users-service, sin path; usar HTTPS en producción. El gateway llama a `/internal/identity/verify` y `/internal/identity/federated`. Obligatoria. |
| `INTERNAL_IDENTITY_SECRET` | Credencial de servicio de al menos 32 bytes enviada a users-service con el esquema `Authorization: Internal`. Debe cargarse desde el gestor de secretos y coincidir en ambos servicios. |
| `DISCORDIA_JWT_SECRET` | Secreto HS256 de al menos 32 bytes. Cargar mediante secretos del despliegue y compartir solo con validadores autorizados (mismo valor en services que validan tokens). |
| `JWT_ISSUER` | Emisor URL del JWT; default `https://gateway.discordia.local`. Debe ser idéntico donde se valide el token. |
| `JWT_ACCESS_TTL` | Duración ISO-8601, default `PT15M`; máximo admitido una hora. |
| `JWT_REFRESH_TTL` | Duración ISO-8601, default `P30D`; máximo admitido 90 días. |
| `RABBITMQ_URL` | Dirección del broker para consumir cambios de contraseña; inyectar como secreto si incluye credenciales. |
| `SESSIONS_EXCHANGE` | Exchange existente; default `notifications.commands`. Debe coincidir con users-service. |
| `SESSION_REVOCATION_QUEUE` | Cola durable del gateway; default `gateway.auth.sessions.revoke.v2`. |
| `SESSION_REVOCATION_ROUTING_KEY` | Binding del evento; default `auth.sessions.revoke.v2`. |
| `SESSION_REVOKED_EXCHANGE` | Exchange fanout de salida; default `auth.session.revoked.v1`. |
| `AUTH_COOKIE_SECURE` | Default `true`. Solo poner `false` en desarrollo local sobre HTTP si el navegador rechaza cookies `Secure` en `localhost`. |

Generar `DISCORDIA_JWT_SECRET` e `INTERNAL_IDENTITY_SECRET` con un generador criptográficamente seguro. No colocar valores reales en `.env.example`, Git, logs o imágenes. Rotar el secreto JWT exige coordinar los servicios que validan tokens y deja inválidos los access tokens todavía vigentes. Usar un certificado TLS confiable para `USERS_IDENTITY_URI`; no desactivar su validación. La credencial interna no debe exponerse al frontend ni reutilizarse como secreto JWT.

La [selección de dependencias y revisión de seguridad](AUTH_DEPENDENCIES.md) se documenta aparte. La decisión de identidad y sus consecuencias de despliegue están en
[`docs/adr/0001-username-as-auth-identity.md`](adr/0001-username-as-auth-identity.md).
