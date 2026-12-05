# Lineamientos de diseño y desarrollo

Este documento establece las reglas obligatorias para diseñar y evolucionar User
Service. Complementa `AGENTS.md` y `ARCHITECTURE.md`; las decisiones específicas
registradas en ADR tienen prioridad cuando exista un conflicto explícito.

## Diseño general

El servicio aplica Domain-Driven Design. El código se organiza por modelos del
dominio y, dentro de cada modelo, se aplica arquitectura hexagonal. Esto implica:

- el dominio expresa entidades, value objects, invariantes, políticas y servicios
  de dominio sin dependencias de Spring, JPA, HTTP u otros detalles externos;
- aplicación coordina el dominio mediante commands, queries y use cases. Puede
  utilizar anotaciones de ensamblado de Spring y generación de código en los
  casos expresamente permitidos más adelante;
- infraestructura contiene controllers, model services, DTO HTTP, persistencia,
  seguridad, transacciones y demás adaptadores;
- las dependencias siempre apuntan hacia el núcleo: infraestructura puede depender
  de aplicación y dominio, aplicación puede depender del dominio y el dominio no
  depende de las capas exteriores;
- las entidades JPA y DTO de transporte nunca sustituyen entidades o value objects
  del dominio.

Las entidades de dominio no deben ser anémicas. Deben proteger sus invariantes y
exponer operaciones con significado de negocio, en lugar de limitarse a getters y
setters. Una transición inválida debe ser imposible o debe fallar explícitamente en
el dominio.

## Flujo de entrada

El flujo habitual de una operación HTTP es:

```text
Controller -> Model Service -> Query / Command / Use Case -> puertos de salida
```

### Controller

Vive en infraestructura. Su única responsabilidad es recibir valores ya mapeados
por Spring desde HTTP, delegar la operación completa y traducir el retorno al código
HTTP correspondiente. No valida reglas de negocio, no transforma modelos, no
consulta repositorios y no interpreta la identidad del solicitante.

Un controller se mantiene corto: delega el mapeo al model service y declara el
contrato con las anotaciones compuestas de `adapter/in/web/openapi`. Los mappers de
traducción entre dominio y DTO HTTP viven en `adapter/in/web/mapper`, nunca en el
propio controller.

### Contrato HTTP y anotaciones compuestas

El contrato OpenAPI es un artefacto versionado en `docs/openapi/openapi.json` y el
CI lo compara contra el que genera el código. Un cambio en las anotaciones de un
controller altera ese archivo, así que agregar o quitar una respuesta, cambiar una
descripción o el esquema de seguridad es un cambio de contrato y debe revisarse
como tal.

Para evitar repetir el mismo bloque en cada endpoint, el adaptador web define
anotaciones compuestas en `adapter/in/web/openapi`:

- `ProblemResponse`: respuesta de error con cuerpo `ProblemDetail`, repetible. Es la
  forma correcta de declarar 4xx con detalle.
- `UnauthorizedResponse`: el 401 sin cuerpo de los endpoints protegidos.
- `BearerOperation` e `InternalIdentityOperation`: la `@Operation` de un endpoint,
  con el esquema de seguridad ya resuelto. El nombre del esquema sale de
  `OpenApiConfiguration`, no de un literal en cada método.

Estas anotaciones usan `@AliasFor` sobre atributos de `@ApiResponse` y `@Operation`.
springdoc las soporta porque las resuelve con `AnnotatedElementUtils`, pero es una
dependencia de implementación: si se cambia de springdoc, hay que volver a exportar
el spec y compararlo.

Un endpoint nuevo sigue el mismo patrón: la respuesta exitosa con su `@ApiResponse`
explícito y las de error con `@ProblemResponse`, `@UnauthorizedResponse` o la
combinación que corresponda.

### Traducción de errores a ProblemDetail

`ARCHITECTURE.md` exige traducir los errores del núcleo a respuestas HTTP en el
adaptador de entrada. Eso vive en `adapter/in/web/exception`:

- `DomainExceptionHandler` es un `@RestControllerAdvice` **global** que agrupa las
  excepciones del dominio por código HTTP, no por controller. Las excepciones del
  núcleo pertenecen a un único agregado, así que un solo advice las cubre todas sin
  ambigüedad entre handlers. Un advice por controller obligaba a repetir el
  `ProblemDetail` y dejaba huecos: la misma excepción traducida en un controller y
  sin traducir en otro.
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
| 401 | credenciales o identidad federada inválidas | `ProblemDetail` con `detail` fijo |
| 403 | `UserAccessDeniedException` del dominio | `ProblemDetail` |
| 403 | Spring Security, rol insuficiente | ninguno (`@ApiResponse` explícito) |
| 404, 409, 422 | excepciones del dominio | `ProblemDetail` (`@ProblemResponse`) |
| 423 | PIN bloqueado | `ProblemDetail` + cabecera `Retry-After` |
| 502 | proveedor federado caído | `ProblemDetail` con `detail` fijo |

Los errores de identidad federada y de PIN llevan un `detail` fijo
(`invalid_credentials`, `invalid_federated_identity`,
`federated_provider_unavailable`, `pin_locked`) en lugar del mensaje de la
excepción: son parte del contrato que consume el gateway, no texto de diagnóstico.
El 423 además publica `Retry-After`, que nunca puede ser `0`.

Esa distinción es la razón de que `@UnauthorizedResponse` exista como anotación
propia y de que el 403 por rol se declare con `@ApiResponse` explícito: en ambos
casos la respuesta es realmente vacía.

### Model Service

Vive en infraestructura porque traduce el modelo de transporte al modelo de
aplicación. Convierte path variables, DTO, principal autenticado u otros valores de
entrada en commands, queries o argumentos de un use case. También convierte el
resultado de aplicación al DTO de respuesta. No implementa reglas de negocio.

Cada model service se define mediante una interfaz y una implementación separada.
Los controllers dependen de la interfaz.

### Commands, queries y use cases

Viven en aplicación:

- un command representa una operación lineal que modifica estado;
- una query representa una operación lineal de lectura y no modifica estado;
- un use case se utiliza cuando la operación necesita combinar commands, queries o
  varias operaciones diferenciadas. No se crea un use case como envoltorio de una
  única operación lineal.

Cada command y query sigue explícitamente este patrón:

```text
<operación>/
  <Operación>Command|Query.java          # record inmutable con los datos
  <Operación>Command|QueryHandler.java   # interfaz de ejecución
  <Operación>Command|QueryHandlerImpl.java
```

El record, la interfaz del handler y su implementación deben vivir juntos en un
paquete propio de la operación, por ejemplo
`application.command.createprofile` o `application.query.getprofile`. Así se evita
mezclar en una carpeta global artefactos de operaciones distintas. La interfaz del
handler es el puerto de entrada de esa operación, aunque esté colocada junto al
record y su implementación para favorecer cohesión y descubribilidad.

Cada use case ejecutable también debe exponer una interfaz propia y tener una
implementación separada. Los consumidores siempre dependen de la interfaz.

## Dependencias de conveniencia permitidas en aplicación

La independencia de aplicación se evalúa por sus contratos y por la dirección de
las dependencias, no por prohibir toda anotación de build o ensamblado. Para reducir
código ceremonial se permiten estas excepciones acotadas:

- `@Component` en implementaciones de commands, queries, use cases y servicios de
  aplicación para que Spring las descubra. La interfaz no lleva la anotación y los
  consumidores continúan dependiendo de ella;
- MapStruct para mappers de aplicación. El mapper se declara como interfaz y la
  implementación generada es un detalle reemplazable;
- Lombok `@Builder` para construir records u objetos de aplicación y
  `@RequiredArgsConstructor` para inyección por constructor.

Estas herramientas no habilitan el uso de HTTP, JPA, repositorios Spring Data,
transacciones u otras APIs de infraestructura dentro de aplicación. Tampoco deben
introducir reglas de negocio en código generado. Si se elimina Spring, MapStruct o
Lombok, los contratos deben permanecer estables: se reemplaza el registro del
componente, la implementación del mapper o el código generado del builder/constructor
sin modificar a sus consumidores.

## Puertos e inversión de dependencias

Aplicación define puertos de entrada para las capacidades que ofrece y puertos de
salida para hashing, tiempo, mensajería o cualquier otra capacidad externa que
necesita. Los contratos de repositorio se ubican en `domain/port/out` y los
adaptadores de persistencia los implementan, sin filtrar Spring Data al núcleo.
Esta organización se adopta incrementalmente según
[ADR 0004](adr/0004-organization-of-domain-and-infrastructure.md); no exige mover
puertos de otras historias cuando se modifica un módulo.

El dominio también utiliza interfaces cuando una política o servicio de dominio
necesita colaborar con otra capacidad sin depender de una implementación concreta.
No se crean puertos o interfaces vacías: deben responder a una colaboración real.

Las reglas locales pertenecen al modelo; las reglas entre modelos o registros
pertenecen a `domain/policy`. Las comprobaciones iniciales pueden modularizarse en
`domain/policy/<módulo>` mediante `run(parámetros)`, y el constructor debe ejecutarlas
siempre. No reciben el modelo completo ni trasladan sus transiciones a aplicación.
Una validación previa de unicidad no evita carreras:
mantener las restricciones de base y la estrategia de concurrencia correspondiente.
Separar la persistencia en `entity`, `repository` y `mapper`, y agrupar configuración
por módulo. Los wrappers transaccionales viven en `configuration/transactionalWrappers`,
en archivos propios, y pueden reutilizar un método transaccional base sin cambiar
las interfaces específicas que consumen los adaptadores. Verificar la herencia del
límite transaccional mediante pruebas con el proxy real de Spring.

Además de los puertos hexagonales, se aplica el patrón interfaz más implementación
a queries, commands, use cases, model services y otros servicios sustituibles. Una
clase no debe depender directamente de otra clase concreta cuando existe una
abstracción estable que representa la colaboración.

## Validación y calidad de inputs

La forma básica del request se valida en infraestructura y las invariantes se
validan nuevamente en el dominio. La validación temprana debe impedir que datos mal
formados lleguen a persistencia o lógica posterior.

Según el tipo de dato, las pruebas deben incluir, entre otros casos aplicables:

- `null`, strings vacíos y strings compuestos solo por espacios;
- caracteres de control no soportados, especialmente `U+0000`;
- tamaños mínimos y máximos y valores justo fuera del límite;
- enteros negativos, desbordados o fuera del rango permitido;
- formatos inválidos y valores que requieren normalización o sanitización;
- métodos HTTP no soportados;
- identificadores, identidad autenticada y combinaciones de campos inválidas.

Sanitizar no reemplaza validar. Los tests deben verificar tanto el valor final
normalizado como el rechazo de entradas que no puedan representarse de forma segura.

## Estrategia de tests

JaCoCo exige al menos 70 % de cobertura de líneas para el servicio. Este porcentaje
es un mínimo y no reemplaza la comprobación de comportamiento.

Deben existir tests unitarios para todos los componentes nuevos o modificados de
estas categorías:

- value objects;
- entidades de dominio;
- commands y sus handlers;
- queries y sus handlers;
- use cases;
- servicios de dominio, aplicación o infraestructura;
- controllers.

Los tests deben cubrir caminos exitosos, errores e invariantes, incluida la
sanitización de inputs cuando corresponda. Cada endpoint debe tener tests de
integración con al menos un caso exitoso y un caso de error. No se eliminan,
comentan o debilitan tests válidos para lograr que una implementación pase.

## Verificación antes de finalizar

Antes de entregar un cambio se debe:

1. compilar con Maven Wrapper;
2. ejecutar tests unitarios y de integración relacionados;
3. ejecutar la suite completa y comprobar el umbral JaCoCo;
4. ejecutar `./mvnw spotless:check`;
5. revisar que dominio no importe infraestructura y que aplicación solo use las
   excepciones de ensamblado y generación expresamente permitidas;
6. verificar que no se agregaron secretos ni artefactos generados;
7. documentar supuestos o decisiones arquitectónicas nuevas.
