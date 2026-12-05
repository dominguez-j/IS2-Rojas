# Server Service

[Consulta AMQP de membresías](docs/asyncapi/server-membership.md) · [Consulta AMQP de lectores de canal](docs/asyncapi/channel-readers.md).

[Permisos v2 para Notifications Service](docs/asyncapi/push-permissions-v2.md).

Contrato HTTP: [docs/openapi/openapi.json](docs/openapi/openapi.json), regenerado
desde el código.

Arquitectura: [ARCHITECTURE.md](ARCHITECTURE.md). Convenciones de desarrollo y
contrato HTTP: [DEVELOPMENT_GUIDELINES.md](docs/DEVELOPMENT_GUIDELINES.md).
Identidad por username y pasos de migración de datos:
[USERNAME-IDENTITY.md](docs/USERNAME-IDENTITY.md).

El endpoint paginado `GET /api/v1/admin/servers` permite al backoffice buscar servidores por
nombre y consultar propietario, fecha de creación y cantidad de miembros. Requiere el rol global
`STAFF` en el claim JWT `roles`.

Los endpoints de investigación bajo `/api/v1/admin/servers/**/investigation` y
`/api/v1/admin/servers/investigations/users/{username}` aportan al backoffice los datos que son
propiedad de este servicio: membresías, canales, reportes y resoluciones de moderación.

La eliminación administrativa `DELETE /api/v1/admin/servers/{serverId}` también exige `STAFF` y
usa el mismo ciclo de vida que la del propietario: marca lógica sincrónica del servidor, sus
categorías y canales, y una baja física asíncrona del servidor y sus datos asociados (roles,
membresías, invitaciones, baneos, transferencias y permisos). La baja de los mensajes se propaga
por el evento `channel.deleted` (outbox -> RabbitMQ -> messaging-service) y también es física.
La eliminación individual de un canal o una categoría también es física; en el canal se
borran además sus overrides de permisos por cascada. El flujo del backoffice no exige ser
propietario, pero comparte el mismo caso de uso.

## Controllers y contrato HTTP

Los controllers no repiten el bloque de `content` de cada respuesta de error. Las
anotaciones compuestas de `src/main/java/com/discordia/server/adapter/in/web/openapi/`
lo resuelven:

```java
@PostMapping
@BearerOperation(summary = "Crear un servidor", description = "...")
@ApiResponse(responseCode = "201", description = "Servidor creado",
    content = @Content(mediaType = "application/json",
        schema = @Schema(implementation = ServerResponse.class)))
@UnauthorizedResponse
@ProblemResponse(code = "409", description = "Ya existe un servidor con ese nombre")
@ProblemResponse(code = "422", description = "El request contiene datos inválidos")
public ResponseEntity<ServerResponse> createServer(...) { ... }
```

Los errores del dominio se traducen a ProblemDetail en un `@RestControllerAdvice`
global (`adapter/in/web/exception`). Agregar o cambiar una anotación cambia el
contrato OpenAPI versionado en `docs/openapi/openapi.json`, así que hay que
regenerarlo y comparar: ver [DEVELOPMENT_GUIDELINES.md](docs/DEVELOPMENT_GUIDELINES.md).

## Maven Wrapper

El repo incluye `mvnw` / `mvnw.cmd` (Maven Wrapper 3.3.4, fijado en `.mvn/wrapper/maven-wrapper.properties` a Maven 3.9.9). Usar siempre `./mvnw` en vez de `mvn` — así todos en el equipo y el CI corren exactamente la misma versión de Maven, sin depender de lo que cada uno tenga instalado localmente. No hace falta tener Maven instalado: la primera vez que se corre `./mvnw`, el script descarga esa versión automáticamente.

> Un clone anterior a `.gitattributes` puede traer `mvnw` con CRLF y fallar con
> `bad interpreter: /bin/sh^M`. Se resuelve con
> `git add --renormalize . && git commit`, o borrando el archivo y volviendo a hacer
> checkout: el `.gitattributes` actual normaliza los finales de línea. Alternativa
> sin instalar nada:
> `java -Dmaven.multiModuleProjectDirectory="$PWD" -classpath .mvn/wrapper/maven-wrapper.jar org.apache.maven.wrapper.MavenWrapperMain <goals>`.

## Setup local

Con Docker (levanta el servicio + Postgres juntos, sin instalar nada más):

```
make up
```

Sin Docker (requiere Postgres corriendo aparte, en `localhost:5432` o apuntado vía `DB_URL`):

```
make run
```

## Comandos

| Comando | Qué hace |
|---|---|
| `make logs` | Muestra los logs de los servicios |
| `make run` | Levanta la app sin Docker |
| `make test` | Corre los tests |
| `make lint` | Valida el formato de código (Spotless) sin modificar nada — es lo que corre el CI |
| `make fmt` | Autoformatea el código |
| `make build` | Empaqueta el `.jar` |
| `make clean` | Elimina los contenedores y volúmenes |
| `make up` | Levanta el compose |
| `make down` | Para el compose |

## Pre-commit

```
pip install pre-commit
pre-commit install
```

A partir de ahí, cada commit corre automáticamente el chequeo de formato y los hooks genéricos (trailing whitespace, archivos grandes, claves privadas) antes de dejarte commitear.
