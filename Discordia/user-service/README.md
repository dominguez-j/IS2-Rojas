# User Service

[Arquitectura implementada de perfiles y avatares](docs/PROFILE_ARCHITECTURE.md).

[Detalles del manejo de imágenes](docs/AVATAR_UPLOADS.md).
[Consulta, eliminación, color y estado de los avatares](docs/AVATAR_API.md).
[Miniaturas: evento, almacenamiento, firma e invalidación](docs/AVATAR_THUMBNAILS.md).
[Recorte visual: carga, edición y lectura](docs/AVATAR_CROP.md).
[Explicación paso a paso del flujo de avatar, broker, inbox y outbox](docs/AVATAR_FLOW.md).
[Migración gradual a anotaciones de Spring](docs/SPRING_ANNOTATION_MIGRATION.md).
[Contrato AsyncAPI de los mensajes publicados y consumidos](docs/asyncapi/README.md).

`POST /internal/identity/verify` y `POST /internal/identity/federated` sólo aceptan llamadas del
gateway con `Authorization: Internal <credencial>`. La credencial se configura mediante
`INTERNAL_IDENTITY_SECRET`, debe tener al menos 32 bytes y debe inyectarse desde el gestor de
secretos del entorno; nunca se guarda su valor real en Git.

Messaging consulta `GET /internal/users/{username}/exists` para validar el destinatario de un DM.
Ese endpoint usa `Authorization: Internal <INTERNAL_SERVICE_SECRET>` (otra credencial, compartida
con los servicios internos) y responde `{"exists": true|false}`. Solo devuelve `true` para cuentas
activas y no eliminadas.

## Identificadores de usuario

`Username` es la identidad canónica e inmutable de una cuenta. La migración Flyway V11 normaliza
`users.username`, lo convierte en la clave primaria, migra las referencias internas y elimina
`users.user_id` (UUIDv7). Los paths de usuario, el `sub` del JWT y el contrato interno de identidad
usan el username normalizado; `/internal/identity/verify` ya no devuelve `userId`.

PostgreSQL usa un heap: una primary key no mantiene por sí sola el orden físico de las filas. V11
ejecuta `CLUSTER` una vez usando `users_pkey`; escrituras posteriores pueden perder gradualmente
ese orden y un recluster periódico, si alguna medición lo justifica, queda como tarea operativa.
La decisión completa está en
[`docs/adr/0002-username-as-user-identity.md`](docs/adr/0002-username-as-user-identity.md).

## Staff y suspensión de cuentas

El rol `STAFF` es global e independiente de los roles de cada servidor. No se puede asignar desde
la API pública. Para habilitar el primer operador del backoffice se actualiza una cuenta existente
mediante una migración operativa controlada:

```sql
UPDATE public.users SET platform_role = 'STAFF' WHERE username = '<username>';
```

Los endpoints `/api/v1/admin/users/**` exigen un JWT con `roles: ["STAFF"]`. Una suspensión
impide nuevos inicios de sesión y genera un evento de revocación para las sesiones activas.
`GET /api/v1/admin/users/{username}` expone al expediente del backoffice el estado y fecha de
registro de una cuenta sin mezclar datos pertenecientes a otros servicios.

## Controllers y contrato HTTP

Los controllers no repiten el bloque de `content` de cada respuesta de error. Las
anotaciones compuestas de `src/main/java/com/discordia/user/adapter/in/web/openapi/`
lo resuelven:

```java
@PostMapping
@BearerOperation(summary = "Configurar el PIN del dispositivo", description = "...")
@ApiResponse(responseCode = "201", description = "PIN configurado",
    content = @Content(mediaType = "application/json",
        schema = @Schema(implementation = DevicePinResponse.class)))
@UnauthorizedResponse
@ProblemResponse(code = "404", description = "La cuenta autenticada no existe o no está activa")
@ProblemResponse(code = "422", description = "El PIN o el identificador del dispositivo son inválidos")
public ResponseEntity<DevicePinResponse> configure(...) { ... }
```

El mapeo entre dominio y DTO va en `adapter/in/web/mapper` (MapStruct), no dentro
del controller. Agregar una anotación nueva cambia el contrato OpenAPI versionado,
así que hay que regenerarlo y comparar: ver
[ARCHITECTURE.md](ARCHITECTURE.md) y
[DEVELOPMENT_GUIDELINES.md](docs/DEVELOPMENT_GUIDELINES.md).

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
## Operación de avatares

Ver [flujos y recuperación durable](docs/AVATAR_OPERATIONS.md),
[separación de vaults](docs/CONFIGURATION_VAULTS.md) e
[historial de cambios](docs/CHANGELOG.md).
