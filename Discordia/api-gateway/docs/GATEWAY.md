# API Gateway

Implementación de API Gateway con Java 21, Spring Boot 4, Spring WebFlux y Spring Cloud Gateway Server WebFlux.

## Rutas de proxy

| Entrada al gateway  | Destino               | Transformación   |
|---------------------|-----------------------|------------------|
| `/users/**`         | `USERS_SERVICE_URI`   | reemplaza `/users` por `/users/api/v1` |
| `/servers/**`       | `SERVERS_SERVICE_URI` | quita `/servers` |
| `/api/v1/channels/**` | `MESSAGING_SERVICE_URI` | conserva el path |
| `/api/v1/conversations/**` | `MESSAGING_SERVICE_URI` | conserva el path |
| `/api/v1/attachments` y `/api/v1/attachments/**` | `BIS_SERVICE_URI` | conserva el path y delega métodos y endpoints a Files Service (FS) |
| `/api/v1/notifications` y `/api/v1/notifications/**` | `NOTIFICATIONS_SERVICE_URI` | conserva el path y delega métodos y endpoints a NS |
| `/api/v1/voice/**`  | `VOICE_SERVICE_URI`   | ninguna          |

Los parámetros de query, el método, el body y los headers se conservan. Spring Cloud Gateway también
agrega los headers `Forwarded`/`X-Forwarded-*` correspondientes.

Spring Security permite el acceso anónimo a `/livez`, `/readyz` y `POST /api/v1/auth/login`, `/api/v1/auth/google`, `/api/v1/auth/refresh`, `/api/v1/auth/logout`, y `POST /api/v1/points/webhooks/mercadopago` (lo llama Mercado Pago; payments-service valida su firma). Las demás rutas
requieren un JWT Bearer válido. Excepto en la ruta de adjuntos, el encabezado Authorization se reenvía al microservicio para sus
validaciones de dominio. El [login y sus requisitos](AUTHENTICATION.md) y la
[cuota por IP](RATE_LIMITING.md) se describen por separado.

## Configuración

### Identidad de usuario para Notifications Service (F6)

Para NS, GW autentica el JWT de usuario y comprueba revocación antes del proxy.
El filtro `NotificationsCloudRunAuth` elimina los headers de entrada
`X-Discordia-Username` y `X-Discordia-Session-Id` y los reconstruye exclusivamente
desde `sub` y `sid` del principal autenticado. Elimina también `Authorization`
del request saliente: NS no reautentica al usuario. El ID token de servicio
continúa en `X-Serverless-Authorization` cuando IAM está habilitado.
Los métodos, paths, body, `If-Match`, `ETag` y estados de NS se conservan.
La ruta pública del OpenAPI conserva su regla independiente y puede reenviarse
sin principal de usuario. Los demás servicios conservan sus contratos actuales.

Azure contiene el GW oficial; el GW de GCP es respaldo de la migración. El cambio
de contrato requiere coordinar versiones de GW y NS. Los ajustes IAM y las
pruebas nuevas de seguridad de invocación quedan fuera de esta implementación.

| Variable               | Docker Compose por defecto    | Descripción                                      |
|------------------------|-------------------------------|--------------------------------------------------|
| `USERS_SERVICE_URI`    | `http://users-service:80`     | Origen del servicio de usuarios, sin `/` final   |
| `SERVERS_SERVICE_URI`  | `http://servers-service:80`   | Origen del servicio de servidores, sin `/` final |
| `MESSAGING_WS_URI`     | `ws://messaging-service:8080` | WebSocket de mensajería (esquema `ws`/`wss`)     |
| `MESSAGING_SERVICE_URI`| `http://messaging-service:8080` | REST de mensajería (canales y conversaciones)  |
| `BIS_SERVICE_URI` | `http://bis:8080` | Origen HTTPS de Cloud Run de FS al habilitar la ruta |
| `BIS_DOWNLOAD_ROUTE_ENABLED` | `false` | Habilita el proxy autenticado de adjuntos |
| `NOTIFICATIONS_SERVICE_URI` | `http://notifications-service:8080` | Origen de la API de instalaciones push |
| `NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED` | `false` | Emite el ID token de Google para invocar NS en Cloud Run |
| `CLOUD_RUN_IDENTITY_PROVIDER` | `gcp-metadata` | Proveedor común de NS y FS. Admite `gcp-metadata` y `azure-federation`. Si falta, se conserva el valor de `NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER` cuando está presente. |
| `VOICE_SERVICE_URI`    | `http://voice-service:80`     | Origen del servicio de voz, sin `/` final        |
| `PAYMENTS_SERVICE_URI` | `http://payments-service:8080` | Pagos y puntos (`/api/v1/points/**`, incluido el webhook de Mercado Pago) |
| `REDIS_URL`            | Obligatoria en Compose        | URL del Redis administrado para rate limiting y refresh tokens |
| `USERS_IDENTITY_URI`   | `USERS_SERVICE_URI`           | Origen HTTP/HTTPS del verificador de identidad   |
| `DISCORDIA_JWT_SECRET` | Obligatoria en Compose        | Secreto HS256 de al menos 32 bytes, compartido con los servicios que validan tokens |
| `JWT_ISSUER`           | URL local de ejemplo          | Emisor que se incluye y valida en los JWT         |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:8081`       | Orígenes web permitidos, separados por comas      |


### Identidad federada de NS desde Azure

Con el proveedor `azure-federation` y la autenticación de Cloud Run habilitada para NS o FS, Gateway necesita estas variables al arrancar. Usar el origen HTTPS canónico de cada servicio. Gateway emite y cachea un ID token independiente para cada audiencia.

| Variable | Formato |
| --- | --- |
| `IDENTITY_ENDPOINT` | URL HTTP(S) local que entrega Azure Container Apps |
| `IDENTITY_HEADER` | Valor sensible que inyecta Azure Container Apps |
| `AZURE_FEDERATION_MANAGED_IDENTITY_CLIENT_ID` | UUID del client ID de la identidad asignada a Gateway |
| `AZURE_FEDERATION_TOKEN_RESOURCE` | URI de aplicación registrada en Entra, por ejemplo `api://<app-id>` |
| `GOOGLE_FEDERATION_PROVIDER_RESOURCE` | `projects/<número>/locations/global/workloadIdentityPools/<pool>/providers/<proveedor>` |
| `GOOGLE_FEDERATION_SERVICE_ACCOUNT` | Email de la cuenta de servicio de Google que puede invocar a los destinos habilitados |

Gateway concede hasta tres segundos a cada llamada de emisión. Reutiliza el ID token por audiencia hasta un minuto antes de su vencimiento. Si el intercambio falla, responde `503` y una petición posterior puede volver a intentarlo.

### Adjuntos en Azure

Configurar `BIS_DOWNLOAD_ROUTE_ENABLED=true` y usar en `BIS_SERVICE_URI` el mismo
origen HTTPS que FS valida en `BIS_MESSAGE_UPLOAD_AUDIENCE`.
La cuenta federada necesita `roles/run.invoker` sobre el Cloud Run de FS. En FS,
`BIS_MESSAGE_DOWNLOAD_GATEWAY_SUBJECT` debe contener el `sub` de esa cuenta de Google
(su ID único numérico). El nombre de la variable del proveedor de NS se admite
como respaldo para reutilizar la configuración que ya está en Azure.

Gateway valida el JWT de sesión y reemplaza las cabeceras de identidad recibidas
del cliente. Envía el ID token de Google en `X-Serverless-Authorization` para Cloud Run
y en `Authorization` para FS. Envía el sujeto de la sesión en `X-Download-Actor`.
FS decide si el usuario puede descargar. Las rutas `/internal/**` de FS quedan fuera
del proxy de adjuntos.

## Swagger/OpenAPI agregado

La UI central permite seleccionar:

- **Users V1**, mediante `/users/v3/api-docs/v1`.
- **Servers V1**, mediante `/servers/v3/api-docs/v1`.
- **Messaging V1**, mediante `/messaging/openapi.json` (la ruta hace `StripPrefix=1` hacia
  `/openapi.json`, que es el path nativo de FastAPI).
- **Notifications V1**, mediante `/notifications/openapi.json`. El Gateway usa su identidad IAM
  para leer el contrato de NS en Cloud Run.
- **Payments V1**, mediante `/payments/openapi.json`, con el mismo esquema que Messaging.
- **Gateway V1**, mediante `/v3/api-docs/v1`, incluidos los endpoints existentes `/api/v1/auth/*`.

Esas URLs atraviesan las mismas rutas del gateway, por lo que los servicios Java exponen su documento
en `/v3/api-docs/v1`. Para que **Try it out** también pase por el gateway, cada especificación debe declarar
`server.url` igual a `/`, porque sus paths ya incluyen `/api/v1/users`, `/api/v1/servers` o
`/api/v1/channels`. Un ejemplo en el microservicio users es:

```java
@Bean
OpenAPI usersOpenApi() {
  return new OpenAPI().servers(List.of(new Server().url("/")));
}
```

Si los microservicios protegen `/v3/api-docs`, el gateway no podrá agregar la documentación sin
configurar también la autenticación correspondiente. Swagger UI está habilitado en esta configuración;
la política de exposición en producción debe definirse junto con la seguridad del sistema.

## Health y observabilidad

- `/livez`: confirma que el proceso HTTP responde.
- `/readyz`: confirma que el gateway terminó de iniciar. No consulta los downstream para evitar que la
  caída de un microservicio saque al gateway completo del balanceador.
- `/actuator/health` e `/actuator/info`: endpoints estándar.
- `/actuator/gateway`: inspección de rutas en modo de solo lectura.

## Logs de notificaciones

El Gateway escribe ECS JSON en consola con `severity` para Cloud Logging.
`LOG_LEVEL` controla el paquete del Gateway y vale `INFO` por defecto.
`DEBUG` y `TRACE` se habilitan para diagnóstico. `WARN` se publica como
`WARNING` y `TRACE` como `DEBUG` en `severity`, conservando `log.level`.
`ENVIRONMENT` y `SERVICE_VERSION` identifican el despliegue si se configuran.

- `notifications.proxy.completed` registra el método, estado HTTP y `request_id`.
  El Gateway genera el ID y lo reenvía a NS como `X-Request-Id`.
- `notifications.proxy.identity_unavailable` y `notifications.proxy.failed`
  distinguen errores al obtener identidad IAM o al hablar con NS.
  En modo federado, `identity.stage` indica `SOURCE_IDENTITY` (Entra), `TOKEN_EXCHANGE` (Google STS) o `TARGET_IDENTITY` (Google IAM Credentials).
- `auth.session.revocation.published` confirma la aceptación por LavinMQ.
  Buscar el mismo `event_id` en NS. `auth.session.revocation.publish_failed`
  distingue rechazo del broker, falta de ruta y espera agotada.
- Los campos de diagnóstico son códigos fijos y tipos de error. Los logs omiten
  JWT, tokens IAM y push, headers de autenticación, cuerpos y URLs de solicitudes.
