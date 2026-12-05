# AGENTS.md — Discordia Java Service

## Propósito

Este repositorio forma parte de **Discordia**, proyecto de Ingeniería de Software II basado en una arquitectura de microservicios.

Este archivo define reglas de trabajo para agentes de IA que modifiquen este repositorio. No reemplaza al `README.md`, los ADR ni la documentación de arquitectura. Ante un conflicto, respetar primero las decisiones documentadas específicamente para el servicio.

## Antes de modificar código

1. Leer `README.md` y [ARCHITECTURE.md](ARCHITECTURE.md).
2. Revisar los ADR enlazados desde `ARCHITECTURE.md` y la documentación disponible. Conservar la distinción entre decisiones aprobadas y propuestas.
3. Inspeccionar la implementación actual antes de crear clases, endpoints o dependencias nuevas.
4. Reutilizar patrones ya presentes en el servicio.
5. No modificar código ajeno a la tarea salvo que sea estrictamente necesario.
6. No introducir nuevas tecnologías, dependencias o infraestructura sin una necesidad concreta y justificada.

## Contexto de arquitectura

Discordia utiliza una arquitectura de microservicios.

- Cada microservicio debe ser responsable de su propio dominio y sus propios datos.
- Un servicio no debe acceder directamente a tablas o repositorios pertenecientes a otro servicio.
- No duplicar lógica de negocio que pertenezca claramente a otro microservicio.
- Respetar los contratos HTTP y eventos existentes.
- No inventar endpoints, eventos, colas o dependencias entre servicios sin revisar primero la arquitectura y los ADR.
- Cuando una decisión arquitectónica no esté definida, hacer el cambio mínimo y dejar explícito el supuesto realizado.

## Stack del servicio

Este template utiliza:

- Java 21
- Spring Boot 4
- Maven Wrapper
- Spring Web
- Spring Validation
- Spring Data JPA
- PostgreSQL
- Spring Security / OAuth2 Resource Server
- MapStruct
- Lombok
- Spotless
- JaCoCo
- Docker / Docker Compose

Usar siempre el Maven Wrapper incluido en el repositorio (`./mvnw` o `mvnw.cmd`) en lugar de asumir una instalación global de Maven.

## Organización del backend

Seguir la arquitectura hexagonal definida en [ARCHITECTURE.md](ARCHITECTURE.md).

- **Dominio:** entidades, objetos de valor e invariantes, independientes de Spring, JPA y transporte.
- **Aplicación:** casos de uso y puertos de entrada/salida; depende del dominio, sin dependencias de infraestructura.
- **Adaptadores de entrada:** controllers y consumidores que traducen contratos e invocan casos de uso.
- **Adaptadores de salida:** implementaciones de puertos mediante JPA, mensajería o clientes externos.
- **Configuración:** conecta implementaciones y aplica seguridad y límites transaccionales de infraestructura.

Para código nuevo y refactors autorizados, aplicar [ADR 0004](docs/adr/0004-organization-of-domain-and-infrastructure.md): puertos de repositorio en `domain/port/out`, políticas en `domain/policy`, persistencia separada en `entity`, `repository` y `mapper`, y configuración por módulo. Los wrappers viven en `configuration/transactionalWrappers`, en archivos propios, y pueden compartir el límite transaccional conservando las interfaces específicas. Las validaciones iniciales se ejecutan desde los constructores mediante políticas `run(parámetros)` por módulo. La adopción es incremental; no migrar historias ajenas a la tarea.

Los puertos de persistencia no extienden interfaces de Spring Data. Los DTO HTTP y las entidades JPA quedan en adaptadores y se mapean al modelo del núcleo. Mantener controllers delgados, sin reglas de negocio ni acceso directo a repositorios.

La estructura documentada es objetivo: no crear clases vacías ni mover código existente sin que la tarea lo requiera.

## API y validación

- Seguir convenciones REST y los contratos existentes del proyecto.
- Usar `GET` para lectura, `POST` para creación, `PATCH` para modificaciones parciales y `DELETE` para eliminación cuando corresponda.
- No crear endpoints redundantes si un recurso existente ya modela la operación.
- Validar requests mediante Bean Validation cuando corresponda.
- Utilizar códigos HTTP coherentes con el resultado de la operación.
- Mantener estable el contrato público salvo que la tarea requiera explícitamente modificarlo.

## Persistencia

- Utilizar Spring Data JPA para el acceso a PostgreSQL.
- No acceder directamente a la base de datos de otro microservicio.
- Las entidades del dominio deben proteger sus invariantes. Evitar reglas de negocio en entidades JPA y repositorios de infraestructura.
- No modificar el modelo de datos sin revisar primero los ADR relacionados con persistencia.
- No crear una segunda fuente de verdad para datos que pertenezcan a otro servicio.

## Mapeos

Cuando exista una separación entre entidades y DTOs, utilizar los patrones actuales del proyecto.

MapStruct ya forma parte del template y debe preferirse para mappings repetitivos cuando aporte claridad. No introducir otra librería de mapping sin necesidad.

## Seguridad

El template incluye Spring Security y OAuth2 Resource Server.

- No desactivar seguridad para resolver una funcionalidad.
- No hardcodear tokens, contraseñas, claves ni secretos.
- Utilizar variables de entorno/configuración para valores sensibles.
- No implementar criptografía o validación de tokens manual si las herramientas existentes ya resuelven el problema.

## Testing

Agregar o actualizar tests cuando la modificación incorpore lógica o comportamiento verificable.

Priorizar:

- tests unitarios para lógica de negocio;
- tests de integración para endpoints o persistencia cuando corresponda;
- casos de error además del camino exitoso.

No eliminar, comentar ni debilitar tests existentes solamente para hacer pasar una implementación.

La configuración del proyecto establece una cobertura mínima del 70% mediante JaCoCo.

## Comandos del repositorio

Comandos preferidos:

```bash
make run
make test
make lint
make fmt
make build
make up
make down
make logs
```

Equivalentes importantes:

```bash
./mvnw test
./mvnw spotless:check
./mvnw spotless:apply
./mvnw clean package
```

## Git y alcance de los cambios

- Mantener cambios pequeños y relacionados con la tarea.
- No realizar refactors masivos sin necesidad.
- No reescribir archivos completos si alcanza con una modificación localizada.
- No borrar documentación, tests o configuración que no esté relacionada con el cambio.
- No trabajar directamente sobre decisiones arquitectónicas sin revisar sus ADR.

## Antes de finalizar una tarea

1. Revisar que el proyecto compile.
2. Ejecutar los tests relacionados.
3. Ejecutar `make lint` o `./mvnw spotless:check`.
4. Verificar que no se hayan agregado secretos ni archivos generados innecesarios.
5. Confirmar que el cambio respete la arquitectura y los contratos existentes.
6. Resumir brevemente qué se modificó y cualquier supuesto relevante.
