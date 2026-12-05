# Lineamientos de diseño y desarrollo

Este documento establece las reglas obligatorias para diseñar y evolucionar Server
Service. Complementa `AGENTS.md` y `ARCHITECTURE.md`; las decisiones específicas
registradas en ADR tienen prioridad cuando exista un conflicto explícito.

## Diseño general

El servicio aplica Domain-Driven Design. El código se organiza por modelos del
dominio y, dentro de cada modelo, se aplica arquitectura hexagonal:

- el dominio expresa entidades, value objects, invariantes, políticas y servicios
  de dominio sin dependencias de Spring, JPA, HTTP u otros detalles externos;
- aplicación coordina el dominio mediante commands, queries, casos de uso y puertos;
  los puertos de persistencia son interfaces del núcleo y no extienden
  `JpaRepository`;
- adaptadores traducen HTTP y persistencia hacia los puertos; configuración
  conecta las implementaciones;
- las dependencias siempre apuntan hacia el núcleo: los adaptadores de entrada
  dependen de aplicación, aplicación depende del dominio y el dominio no depende
  de las capas exteriores;
- las entidades JPA y DTO de transporte nunca sustituyen entidades o value objects
  del dominio.

Las entidades de dominio no deben ser anémicas. Deben proteger sus invariantes y
exponer operaciones con significado de negocio, en lugar de limitarse a getters y
setters. Una transición inválida debe ser imposible o debe fallar explícitamente en
el dominio.

## Flujo de entrada

```text
Controller -> ApplicationService -> casos de uso -> puertos de salida
```

### Controller

Vive en `adapter/in/web/controller`. Recibe valores ya mapeados por Spring desde
HTTP, delega la operación completa y traduce el retorno al código HTTP
correspondiente. No valida reglas de negocio, no consulta repositorios y no
interpreta la identidad del solicitante más allá de `Principal`.

Un controller se mantiene corto y declara su contrato con las anotaciones
compuestas de `adapter/in/web/openapi`.

### Contrato HTTP y anotaciones compuestas

El contrato OpenAPI es un artefacto versionado en `docs/openapi/openapi.json`.
Para evitar repetir el mismo bloque en cada endpoint, el adaptador web define
anotaciones compuestas en `adapter/in/web/openapi`:

- `ProblemResponse(code, description)`: respuesta de error con cuerpo
  `ProblemDetail`, repetible. Es la forma correcta de declarar 4xx con detalle.
- `UnauthorizedResponse`: el 401 sin cuerpo de los endpoints protegidos. Spring
  Security responde antes de entrar al controller, así que no hay cuerpo.
- `BearerOperation(summary, description)`: la `@Operation` de un endpoint
  protegido, con el esquema de seguridad ya resuelto. El nombre del esquema sale
  de `OpenApiConfiguration`, no de un literal en cada método.

Estas anotaciones usan `@AliasFor` sobre atributos de `@ApiResponse` y
`@Operation`. springdoc las soporta porque las resuelve con
`AnnotatedElementUtils`, pero es una dependencia de implementación: si se cambia
de springdoc, hay que volver a exportar el spec y compararlo.

Un endpoint nuevo sigue el mismo patrón: la respuesta exitosa con su `@ApiResponse`
explícito y las de error con `@ProblemResponse`, `@UnauthorizedResponse` o la
combinación que corresponda.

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

### Traducción de errores a ProblemDetail

`ARCHITECTURE.md` exige traducir los errores del núcleo a respuestas HTTP en el
adaptador de entrada. Eso vive en `adapter/in/web/exception`:

- `DomainExceptionHandler` es un `@RestControllerAdvice` **global** que agrupa las
  excepciones del dominio por código HTTP, no por controller. Las excepciones del
  núcleo pertenecen a un único agregado, así que un solo advice las cubre todas sin
  ambigüedad entre handlers.
- `GlobalExceptionHandler` traduce los errores del framework de Spring.
- `ProblemDetailFactory` construye el cuerpo RFC 9457 y es la única fuente del
  formato. Es una utilidad estática sin dependencias: las slices `@WebMvcTest`
  registran los `@RestControllerAdvice` pero no los `@Component` del servicio, así
  que un advice no puede depender de un bean inyectado en pruebas de controller.

Qué código aparece en qué capa, y por qué algunos errores no llevan cuerpo:

| Código | Quién lo produce | Cuerpo |
|---|---|---|
| 400 | parseo de la petición | ninguno |
| 401 | Spring Security | ninguno (`@UnauthorizedResponse`) |
| 403 | `*AccessDeniedException` del dominio | `ProblemDetail` |
| 403 | Spring Security, rol insuficiente | ninguno (`@ApiResponse` explícito) |
| 404, 409, 422 | excepciones del dominio | `ProblemDetail` (`@ProblemResponse`) |

Esa distinción es la razón de que `@UnauthorizedResponse` exista como anotación
propia y de que el 403 por rol se declare con `@ApiResponse` explícito: en ambos
casos la respuesta es realmente vacía.

## Mapeo

`MapStruct` se usa para los mapeos repetitivos. La regla es que cada mapper viva
en el adaptador que consume su salida:

- `adapter/in/web/mapper` traduce el dominio a los DTO de `in/web/dto`:
  `ServerResponseMapper`, `ChannelResponseMapper`, `CategoryResponseMapper`,
  `ServerMemberResponseMapper` y `AdminServerResponseMapper`. También resuelven
  las formas compuestas, como la página del backoffice y los canales agrupados por
  categoría, para que el controller no arme el cuerpo a mano.
- `adapter/out/persistence` traduce entre el dominio y la entidad JPA, y nada más.

La razón es que los DTO son un detalle del adaptador web: un mapper de
persistencia que los conoce convierte a la salida en un contrato de entrada, y
`adapter/out` termina importando `adapter/in`. Un controller no debe mapear a mano
lo que un mapper puede resolver.

## Verificación del contrato OpenAPI

`docs/openapi/openapi.json` se genera desde el código con
`OpenApiSpecificationExportIntegrationTest`. Después de tocar anotaciones de un
endpoint hay que exportar y comparar:

```bash
./mvnw -Djacoco.skip=true -Dtest=OpenApiSpecificationExportIntegrationTest \
  -Dopenapi.output=target/openapi.json test
```

La comparación debe hacerse sobre el JSON parseado, no con un `diff` de texto. El
spec versionado y el generado tienen el mismo formato, así que un `diff` de líneas
solo señala diferencias reales. Si algún clon anterior a `.gitattributes` trajo el
archivo con CRLF, el diff reporta cientos de líneas sin que el contrato haya
cambiado; `git add --renormalize .` lo corrige.

Cuando el cambio sea intencional, regenerar el archivo versionado con el mismo
comando y revisarlo como parte del diff.

El job `contract` del CI hace esa comparación con `oasdiff` y falla ante cualquier
diferencia, no solo ante breaking changes. También corre `oasdiff breaking` contra
el spec de `main`, y Schemathesis contra el servicio levantado. Para reproducirlo
localmente: `./scripts/ci-local.sh contract`.

## Comandos

```bash
make test    # suite completa
make lint    # Spotless en modo check, lo que corre el CI
make fmt     # Spotless apply
make build   # empaquetado
```

El umbral de cobertura es 70% (JaCoCo) y no reemplaza pruebas de las reglas de
negocio.