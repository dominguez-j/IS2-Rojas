# Rate limiting del gateway

## Política actual

El gateway aplica token buckets separados según el tipo de operación y el servicio de destino:

| Operación | Reposición | Ráfaga |
| --- | ---: | ---: |
| Lecturas (`GET` y `HEAD`) | 20 tokens/s | 30 |
| Escrituras (`POST`, `PUT`, `PATCH` y `DELETE`) | 5 tokens/s | 10 |
| Crear, aceptar o revocar invitaciones | 2 tokens/s | 5 |
| Login local, Google y PIN | 1 token/s | 5 |
| Refresh y logout | 5 tokens/s | 10 |
| Registro | 1 token/s | 5 |

Listar invitaciones es una lectura normal. Crear, aceptar y revocar pasan por la cuota más lenta de
invitaciones antes que por la ruta genérica de escrituras. Los IDs de las rutas separan además las
cuotas de User Service, Server Service y backoffice: consumir una no reduce los tokens de otra.

Una solicitud sin tokens disponibles recibe HTTP `429` y no llega al microservicio. Como los tokens
se reponen con el tiempo, **esto no es una ventana móvil estricta**: el resultado puede diferir de
contar solicitudes en intervalos exactos de 1000 ms. Los endpoints de health, actuator y Swagger UI
no pasan por estos filtros.

`/livez` y `/readyz` son públicos y no tienen rate limiting por ahora. Spring Security se ejecuta
antes del filtro de rutas del gateway: una solicitud sin autenticación hacia `/users/**` o
`/servers/**` recibe `401` antes de consumir cuota. Las solicitudes que superan esa capa sí están
sujetas al límite. El filtro de login se ejecuta antes de Spring Security, para limitar también
requests inválidas. Las rutas protegidas usan `sub` del usuario autenticado como clave, con prefijo
`user:`. Si una ruta permite acceso sin autenticación, usa la IP como fallback con prefijo `ip:`.
Login, refresh, logout y registro siempre usan IP porque su filtro se ejecuta antes de disponer de un
principal autenticado. Si hay un reverse proxy delante, debe asegurarse que la IP remota represente
al cliente antes de confiar en los headers de forwarding.

## Implementación en Redis

Cada ruta usa el filtro `RequestRateLimiter` de Spring Cloud Gateway con `RedisRateLimiter`. El
`KeyResolver` de rutas protegidas toma el principal autenticado y conserva la resolución por IP como
fallback. El ID de la ruta y la clave resuelta separan los buckets. Todas las cuotas consumen un token
por solicitud. Spring Cloud Gateway ejecuta internamente su propio script Lua para operar sobre
Redis; **el gateway no mantiene un script Lua propio**. Para rate limiting, Redis guarda solo el
estado efímero de los buckets, no historial permanente. Autenticación utiliza namespaces separados
para refresh tokens y revocación de sesiones, descritos en [AUTHENTICATION.md](AUTHENTICATION.md).

El limitador integrado permite la solicitud si Redis falla. Para conservar la política acordada de
*fail-closed*, un adaptador Java detecta esa respuesta y devuelve HTTP `500` con
`{"error":"rate_limit_unavailable"}` sin reenviarla. Si no se puede determinar la IP, devuelve
HTTP `500` con `{"error":"client_ip_unavailable"}`. No se deben registrar claves completas ni IP en
los logs de errores.

## Configuración y despliegue

Redis es administrado fuera de este Compose. El gateway recibe la conexión completa en `REDIS_URL`,
que es obligatoria para levantarlo con Compose. Se acepta una URL `redis://` sin TLS o `rediss://` con
TLS, por ejemplo `rediss://user:password@redis.example.com:6380`. Spring Boot vincula esa variable a
`spring.data.redis.url`, que incluye host, puerto y credenciales; no se usan `REDIS_HOST` ni
`REDIS_PORT`. La URL real suele contener secretos: cargarla como variable del entorno o en un archivo
`.env` local no versionado y no registrarla en logs.

No se requiere la red externa `discordia`. Los destinos `USERS_SERVICE_URI` y `SERVERS_SERVICE_URI`
deben configurarse con direcciones alcanzables desde el contenedor del gateway cuando los servicios
se despliegan por separado. Los valores de ejemplo `http://users-service:80` y
`http://servers-service:80` solo sirven si esos nombres se resuelven desde el despliegue del gateway;
no se resolverán automáticamente en este Compose independiente.

Fuera de Compose, `REDIS_URL` tiene como default de desarrollo `redis://localhost:6379`; en un
despliegue real hay que definir la URL del proveedor. La dependencia Redis reactiva ya está declarada
en `pom.xml`. Si el proveedor utiliza una CA privada, además de `rediss://` habrá que configurar un
SSL bundle/truststore confiable para la JVM; no se debe desactivar la verificación del certificado.
Redis se usa solo para contadores efímeros.
