# Selector de cuentas por instalación en Gateway

Fecha: 26/11/2026. Preparado con `gateway-implementation-plan`.
Rama objetivo: `feat/JIRA-384-manejar-multiples-cuentas`.
Estado propuesto. Acompaña el plan frontend `docs/plans/account-switcher.md` de
`union_frontend`. La verificación con push requiere trabajo coordinado en NS.
El plan correspondiente en `notifications-service` es
`docs/plans/asociaciones-push-multicuenta.md`.
**B** bloquea la entrega de su fase y **NB** puede completarse después.

GW es dueño de las vinculaciones de cuentas y del cupo, inicialmente cinco por
instalación. PostgreSQL conserva la lista, aunque se pierdan las sesiones. Redis
conserva las sesiones renovables y permite rechazar un JWT ya emitido cuando se
quita una cuenta. NS conserva la asociación push, su pausa y su vigencia de 15
días. El cupo se consulta en GW. Cambiarlo requiere una sola configuración.

## Contratos y punto de partida

| Parte | Implementado hoy | Contrato propuesto |
| --- | --- | --- |
| Autenticación | `LoginController` y `LoginService` atienden contraseña, Google, 2FA y PIN. Users Service verifica identidad. | Reusar esos mecanismos y vincular solo al usuario canónico verificado tras completar el flujo. |
| Web y nativo | `__session` rotativa para web, refresh en el body para móvil y cookie propia del backoffice. | En el modo nuevo, una credencial opaca de instalación selecciona sesiones renovables en GW. Web usa una cookie `HttpOnly` y nativo guarda el equivalente en SecureStore. Los clientes anteriores conservan el contrato durante la transición. |
| Datos | Redis guarda refresh y revocación. F1 agrega PostgreSQL y Flyway bajo un flag desactivado por defecto. | La sesión vinculada por `sid` y su vencimiento en Redis se incorporan en F2. |
| JWT | GW valida el JWT y consulta revocación en Redis antes del proxy. El subject es el username. | Mantener autorización de usuario por `sub` y `sid`. Consultar Postgres al vincular, listar, quitar, emitir o renovar. Validar los JWT vinculados con una comprobación de sesión positiva en Redis. |
| NS | F6 reconstruye la identidad de usuario desde GW. NS mantiene un solo registro por token push y entorno. | NS debe separar destino físico y asociación por cuenta antes de habilitar push multicuenta. Los destinatarios salen de NS, no del cliente. |

Referencias internas: [autenticación](../AUTHENTICATION.md), [proxy](../GATEWAY.md),
[identidad por username](../adr/0001-username-as-auth-identity.md) y
[dependencia de Users Service](../USER_IDENTITY_DEPENDENCY.md).

Todos los paths siguientes son **propuestos**. GW los atiende localmente bajo
`/api/v1/auth/device`, que debe estar cubierto por el reenvío same-origin del
frontend web. Aplicar `Cache-Control: no-store` y las cuotas de autenticación
según operación. Ninguna ruta acepta un ID público de instalación como prueba
de control ni selecciona la cuenta desde headers de identidad del cliente.

| Operación | Método y path relativo a `/api/v1/auth/device` | Contrato |
| --- | --- | --- |
| Crear contexto | `POST /api/v1/auth/device` (ruta base) | Devuelve `200` con `accounts: []` y `accountLimit` si crea la instalación. Si recibe una credencial válida, reutiliza el contexto y devuelve su listado. Web recibe `Set-Cookie`. Nativo recibe la credencial opaca para SecureStore solo al crear. Fallar ante almacenamiento no disponible. |
| Listar | `GET /accounts` | `200 {accountLimit, accounts: [{username, sessionState}]}`. Estados `ready`, `reauth_required` y `removing`. El listado durable usa PostgreSQL. Redis aporta estado de sesión en una lectura agrupada y un fallo de Redis se informa como indisponibilidad, no expiración. |
| Agregar o reautenticar | `POST /accounts/login`, `/accounts/google`, `/accounts/two-factor`, `/accounts/pin` | Reusar cuerpos y resultado de desafío actuales. El query param `expectedUsername` en login, Google y PIN indica reautenticación. Verificar que coincida con la identidad autenticada y que el vínculo todavía exista, o devolver `404 account_not_linked` si se quitó. Si la identidad difiere, devolver `403 account_identity_mismatch`. Sin esa expectativa, un alta explícita puede crear un vínculo. El desafío 2FA preserva estas condiciones. El éxito devuelve `{username, accessToken, expiresIn}`. Si es nueva y supera el cupo, `409 account_limit_reached` con `accountLimit`. |
| Obtener o renovar acceso | `POST /accounts/{username}/refresh` | Valida credencial, vínculo activo y sesión Redis vigente antes de emitir un JWT para ese usuario. `200 {username, accessToken, expiresIn}`. `401 reauth_required` para vínculo con sesión perdida, vencida o revocada. `404 account_not_linked` para vínculo ausente. |
| Quitar | `DELETE /accounts/{username}` | `204` tras revocar el `sid`, quitar el vínculo y terminar el intento directo de publicar el aviso guardado. Si el vínculo ya está ausente, `204` idempotente. Una falla de LavinMQ conserva el aviso pendiente. Un fallo en el retiro local devuelve `503`. |

Para rutas que operan sobre un contexto existente, credencial ausente o inválida
devuelve `401 device_session_required`. Un `503` identifica indisponibilidad de
una dependencia. No usar ausencia de credencial, ni timeout de base o cache,
como permiso para recrear una vinculación. La creación explícita de un contexto
vacío y la validación de las credenciales de una cuenta son pasos separados.
Enviar `X-Client: web` o `X-Client: native` a las rutas nuevas y omitir
`Authorization`. Nativo recibe `deviceCredential` solo al crear su contexto.

## F1 · Persistir instalaciones y vínculos

**Problema.** Un borrado de Redis hace desaparecer la sesión. El selector
necesita distinguir entre sesión perdida y cuenta quitada.

**Propuesta.** Incorporar PostgreSQL y migración Flyway aditiva con dos tablas
propias de GW. La instalación guarda `id`, hash de credencial opaca, fechas y
vencimiento del contexto. El vínculo guarda `installation_id`, `username`,
`sid`, estado y fechas. La clave `(installation_id, username)` asegura un vínculo
por cuenta. Guardar la referencia de sesión, sin persistir access tokens,
contraseñas o refresh tokens. Serializar el alta de una cuenta nueva sobre la
fila de instalación para contar y crear en una transacción. El cupo incluye
vínculos sin sesión válida y retiros aún pendientes.

**Aceptación.** Un borrado de Redis conserva la lista. Dos altas concurrentes en
el último lugar solo agregan una cuenta. Volver a autenticar una cuenta ocupa
su mismo lugar.

- [x] **B · 1.1 · Integración SQL.** Probar migración limpia, transacciones, aislamiento de instalaciones, unicidad, quinto lugar concurrente y reautenticación al tope con PostgreSQL real. `DeviceAccountsPostgresTest` ejecutado contra PostgreSQL 18.6.
- [x] **B · 1.2 · Persistencia.** Agregar `V1__device_accounts.sql`, repositorio reactivo R2DBC y Flyway por JDBC para el arranque. Configurar `ACCOUNT_SWITCHER_ENABLED=false`, `DEVICE_ACCOUNT_LIMIT=5` y `DEVICE_CONTEXT_TTL=P90D`. El README documenta conexión, rol y limpieza. La prueba SQL verifica que extender un contexto vencido no lo reactive.
- [x] **B · 1.3 · Identidad de instalación.** Emitir una credencial aleatoria y guardar su hash. Preparar la cookie web `__discordia_device` con `HttpOnly`, `Secure`, `SameSite=Strict`, host actual y `Path=/api/v1/auth/device`. Preparar la lectura del header nativo `X-Discordia-Device-Session`. `DeviceCredentialTransportTest` comprueba atributos, separación de cookies legadas y rechazo de transportes ambiguos. La integración HTTP se prueba en F2.

## F2 · Agregar y cambiar de cuenta

**Problema.** Hoy la cookie web y el refresh nativo representan una sesión. El
login de B en modo nuevo debe dejar utilizable la sesión de A.

**Propuesta.** `DeviceAccountsController` y `DeviceAccountSessionService`
coordinan la credencial de instalación, los verificadores usados por `LoginService`
y un nuevo registro de sesión vinculada por `sid` en Redis. Registrar el vínculo
solo al concluir las verificaciones de identidad. Asociar el desafío 2FA al
contexto de instalación. En este modo la credencial de instalación autoriza el
refresh de las cuentas vinculadas y vigentes. Cada cuenta tiene su propia sesión
en Redis, sin emitir refresh tokens por cuenta al cliente nuevo. Esto unifica
el protocolo y amplía al selector nativo la decisión de credencial compartida.

Conservar `sub`, `sid`, roles, emisor y formato Bearer. Añadir un claim firmado
`session_mode: linked_device` y exigir una sesión positiva en Redis desde la
primera emisión. Revalidar la asociación en PostgreSQL al emitir o renovar.
Mantener TTL deslizante de
30 días por defecto en Redis por cuenta. Renovar solo la solicitada. La selección
visible es local al cliente y evita que dos pestañas se cambien mutuamente de
cuenta. El contexto y la lista durable pueden seguir existiendo con sesiones
vencidas. Si se pierde Redis, reautenticar únicamente la cuenta elegida.

**Aceptación.** A y B conservan sesiones distintas. Un selector manipulado no
emite JWT para otra instalación. Recuperar B no renueva A. Una dependencia
indisponible produce un error temporal. Nadie excede el cupo usando un flujo de
login alternativo para vincular cuentas.

- [x] **B · 2.1 · Pruebas de contrato.** `DeviceAccountsHttpTest` verifica ocho escenarios con PostgreSQL y Redis reales. Cubre web y nativo, login, 2FA, Google y PIN, cupo, aislamiento y el tratamiento de una sesión perdida o un fallo de Redis. `LoginIntegrationTest` conserva la cobertura del flujo legado.
- [x] **B · 2.2 · Emisión y listado.** Reusar los verificadores de identidad y mapear los códigos acordados. El JWT de una sesión vinculada requiere un registro positivo por `sid`. La generación Redis del username permite invalidar todas sus sesiones vinculadas al cambiar la contraseña. Una reautenticación invalida el `sid` anterior antes de reemplazarlo.
- [x] **B · 2.3 · Límites y fallos.** Presupuesto inicial configurable de 2 s para operaciones SQL y sesión vinculada. Reusar cuotas por IP de login y sesión. Probar `429` y `503`. Responder con `Cache-Control: no-store` y comprobar PostgreSQL desde `/readyz` cuando el modo esté habilitado.
- [x] **B · 2.4 · Transporte HTTP.** Aplicar CORS y exigir `X-Client` para proteger el uso web de la cookie. La credencial nativa se entrega solo al crear el contexto y su canal rechaza `Origin`. Las pruebas verifican separación de las cookies legadas y del backoffice. La comprobación a través de Vercel queda en B · 4.2.

`./mvnw verify` con PostgreSQL y Redis aislados terminó con 136 pruebas aprobadas
y una prueba opcional de LavinMQ omitida. JaCoCo midió 94,65 % de líneas del GW
y 95,32 % del paquete del selector. Spotless pasó.

## F3 · Impedir uso después de quitar una cuenta

**Problema.** Una validación SQL solo al renovar dejaría usable durante un tiempo
un JWT ya emitido. Una pérdida de Redis no puede equivaler a una sesión válida.

**Propuesta.** `JwtConfiguration` usa el modo firmado para seleccionar entre
la comprobación legada y una lectura positiva de la sesión vinculada en Redis.
Aceptar el JWT vinculado solo si su `sid` y subject siguen activos y coinciden.
Ausencia rechaza y error de almacenamiento falla cerrado. PostgreSQL valida la
vinculación al emitir y renovar, sin participar en la validación de cada JWT.

El retiro pasa por un estado durable `removing` que bloquea emisiones nuevas.
Serializar ese cambio y la renovación por vínculo. Eliminar la sesión positiva
en Redis y completar el retiro durable antes del `204`. Si falla un paso,
permitir reintentar el `DELETE` y reconciliar retiros pendientes al recuperar
conectividad. No reactivar el vínculo desde una sesión recordada. Un nuevo
login explícito puede volver a agregar la cuenta tras completar el retiro. La
reautenticación puede renovar la sesión de un vínculo existente después de
revocar la anterior.
Guardar `auth.session.revoked.v1` en una tabla de salida en la misma operación
SQL que elimina el vínculo. Después del commit, intentar publicar el evento
final directamente en LavinMQ. El `204` espera ese intento y se devuelve si el
retiro local está completo, incluso ante error o timeout de LavinMQ. El barrido
de las 09:00 y las 21:00 de Buenos Aires recupera retiros y publicaciones
pendientes con el mismo `event_id`. Verificar en F4 la aplicación de las bajas
en NS y la convivencia con el logout clásico.

**Aceptación.** Tras un `204`, ni refresh ni JWT anterior sirven. Tras borrar
Redis, la lista se conserva y todo JWT vinculado sin sesión positiva se rechaza.
Una carrera entre refresh y retiro nunca deja un JWT utilizable después del `204`.

- [x] **B · 3.1 · Regresiones.** Las pruebas HTTP verifican carrera refresh/DELETE, retiro aislado por instalación, reintentos ante fallos de Redis y PostgreSQL y recuperación con un `sid` nuevo. La validación Bearer se probó sin acceso al repositorio PostgreSQL.
- [x] **B · 3.2 · Revocación y recuperación.** `DELETE` serializa el retiro con alta y refresh. `V2__device_account_revocations.sql` conserva el aviso pendiente y el job reintenta con un `event_id` estable. Se probó la recuperación por el job y que un retiro anterior no afecte un `sid` nuevo.
- [x] **B · 3.3 · Limpieza de instalaciones vencidas.** El job aplica la revocación por lotes. Purga después de la retención configurable y de la confirmación de NS. La prueba cubre una publicación fallida, su reintento y la conservación de otra instalación del mismo usuario.

Verificación focalizada con PostgreSQL y Redis aislados. Pasaron 33 pruebas del
selector, el logout y la publicación. Cobertura de líneas del paquete `auth.device`
96,87 %. El servicio de retiro alcanzó 100 % de líneas y ramas.
Spotless pasó.

- [x] **B · 3.4 · Despacho directo según el [ADR de logout del Gateway](../adr/0002-gateway-logout-event-publication.md).** El retiro del selector espera el intento, conserva el `204` si falla LavinMQ y deja el aviso para el barrido. El logout clásico conserva su publicación best-effort directa. El barrido recupera más de un lote de avisos del selector en la misma corrida.

### F3 · Confirmar la baja de push en NS

**Problema.** El outbox del selector termina con la confirmación de publicación
de LavinMQ. Si se pierde la cola de NS, puede quedar una asociación activa.

**Propuesta.** Solo la publicación durable del selector lleva la cabecera AMQP
booleana `x-discordia-ns-confirm=true`. Se conserva el cuerpo de
`auth.session.revoked.v1`. NS responde tras el commit con `event_id` y
`session_id` al exchange directo durable `auth.session.revocation-applied.ns.v1`
con clave `applied`. GW enlaza su cola durable
`gateway.auth.session.revocation-applied.ns.v1`. Ambos servicios usan
`SESSION_REVOKED_NS_CONFIRMATION_EXCHANGE` en el mismo vhost. Restringir la
publicación en ese exchange a la identidad de NS. El consumidor del GW cierra la
tarea solo si coinciden ambos IDs. El barrido habitual reenvía tareas sin
respuesta y el `204` continúa dependiendo del retiro local y el intento de
publicación acotado. El logout clásico conserva su único intento.

**Aceptación.** Si se pierde una confirmación, NS aplica la baja una vez y
vuelve a confirmar al recibir el mismo evento. GW conserva la tarea hasta
recibir la confirmación, incluso si LavinMQ ya aceptó el primer intento.

- [x] **B · 3.5 · Integración.** Se verificó el retiro y su replay con GW, NS, PostgreSQL, Redis y LavinMQ aislados. GW conservó la tarea cuando se perdió la primera orden y al perderse la primera confirmación; el segundo replay confirmó la baja sin tocar el `sid` nuevo.

El test conjunto vive en `DeviceAccountsHttpTest`. Usa NS real con el modelo
multicuenta habilitado en una base desechable. Arrancar PostgreSQL, Redis,
LavinMQ y la imagen de NS en Docker. Configurar las variables de prueba SQL y
Redis del [README](../../README.md#persistencia-del-selector-de-cuentas),
`NS_TEST_LAVINMQ_URL` y `GW_TEST_NS_URL`. Ejecutar
`./mvnw -Dtest=DeviceAccountsHttpTest,SessionRevocationPublisherTest test`.
El escenario usa un vhost aislado porque retira temporalmente el binding de
revocación de NS y consume una confirmación para simular su pérdida.

## F4 · Integración y activación gradual

**Problema.** Revisiones antiguas pueden desconocer el modo de sesión nuevo.
Además, NS todavía rechaza que dos cuentas compartan una suscripción.

**Propuesta.** Primero migración y validación del nuevo modo en todas las
réplicas capaces de recibir esos JWT. Luego habilitar rutas y frontend en un
entorno de prueba. Se conservan logins legados. Primera vinculación en el
selector requiere login explícito. Una importación silenciosa es aparte.

La adopción de push queda condicionada a NS. NS debe separar suscripción única
por entorno y asociaciones de cuenta, validar control de instalación para ligar
una cuenta a la suscripción, y mantener control de concurrencia por asociación
y por rotación del destino. Un ID público o un token push por sí solos son
insuficientes como prueba de control. Durante el diseño de esa integración,
acordar un mecanismo verificable acotado a instalación y cuenta que NS pueda
validar sobre el canal GW→NS, sin interpretar esa señal como autenticación del
usuario ni llamar a Postgres de GW. Resolver la migración de registros previos,
la carrera de logout tardío por `sid` y la baja push explícita de una sola cuenta
durante el retiro. GW conserva el aviso hasta que NS confirme la baja. Antes
del corte, verificar el exchange y la cola de respuesta en el vhost y limitar
la publicación del resultado a la identidad de NS. Desplegar NS con soporte
para la confirmación y todas las réplicas de GW con el consumidor nuevo antes
de activar el selector.
Para destinos nuevos, el JWT vinculado contiene `device_installation_id`, tomado
del vínculo que GW valida al emitir el JWT. Se mantiene la comprobación de
revocación vigente. El filtro `NotificationsCloudRunAuth` elimina
`X-Discordia-Installation-Id` de la entrada y la reconstruye desde el principal
autenticado cuando la sesión es vinculada. El proxy conserva método, ruta y
`If-Match` para ambas rutas de NS de JIRA-384. NS retorna `ETag`, que GW expone
al navegador mediante CORS. Una sesión legada sigue usando el contrato anterior.
Para que un JWT vinculado emitido antes del cambio reciba el claim, debe renovarse.

Conservar la pausa y el lease de 15 días por asociación. El
payload incluye `recipientUsername` y puede incluir `recipientAlias` público.
Estas son garantías externas para el corte, no tareas de código de GW.

**Aceptación.** Clientes legados y nuevos conviven. Una reversión conserva la
validación de los JWT nuevos hasta que venza el último emitido o se invaliden
todos. La integración push solo se activa tras confirmar contrato de NS e IAM
del flujo F6.

- [ ] **B · 4.1 · Compatibilidad y rollback.** Ensayar migración aditiva, despliegue mixto, reversión de flags y JWT de cada modo. Deshabilitar primero el selector en el frontend. Drenar los retiros y los avisos pendientes antes de apagar el mantenimiento de GW. Conservar el validador de `linked_device` durante la ventana de tokens vigentes y retener los datos para volver a habilitar.
- [ ] **B · 4.2 · Verificación operativa.** Ejecutar `./mvnw verify` con Java 21, DB y Redis aislados. Probar desde navegador el tránsito de la cookie por el rewrite `/api/v1/auth/:path*` de Vercel en un despliegue de prueba. Verificar app nativa y corte coordinado Azure/NS. Medir operaciones Redis, latencia de emisión y refresh, conexiones SQL y frecuencia de `reauth_required`. Definir métricas por resultado, nunca por tokens ni cookies.
- [ ] **NB · 4.3 · Migración silenciosa de sesión legada.** Evaluar importar una sesión válida al primer uso. Queda fuera del primer corte para conservar interoperabilidad y medir antes el costo del login inicial.

**Verificación local de F4.** `./mvnw verify` con PostgreSQL, Redis y LavinMQ
aislados aprobó 151 pruebas sin omisiones. JaCoCo midió 95,24 % de líneas para GW
y 96,87 % para el selector. Dos pruebas nuevas verifican el upgrade V1→V2 con
un vínculo existente y que, con el selector desactivado, GW puede seguir
validando el JWT vinculado sin PostgreSQL y rechazarlo tras la revocación.

Próximo paso en GW: validar el despliegue mixto y el rollback en un ambiente
de prueba. La prueba de Vercel y el corte push siguen pendientes.
