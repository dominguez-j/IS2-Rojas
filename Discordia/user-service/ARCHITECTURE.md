# Arquitectura de User Service

Las reglas generales de implementación y pruebas están documentadas en
[`docs/DEVELOPMENT_GUIDELINES.md`](docs/DEVELOPMENT_GUIDELINES.md).
La organización de paquetes y los límites de políticas, repositorios y wrappers
transaccionales se definen en [ADR 0004](docs/adr/0004-organization-of-domain-and-infrastructure.md).

## Dominio y límites

User Service administra la identidad y las cuentas de Discordia.

| Responsabilidad propia | Alcance |
|---|---|
| Cuentas | Registro e identidad del usuario |
| Perfil | Consulta y edición de los datos del perfil y referencia del avatar |
| Recuperación | Reglas para recuperar acceso a una cuenta |
| Autenticación y sesiones | Casos de uso de acceso, cierre y ciclo de sesión; coordinación con el mecanismo de identidad que se defina |
| Bloqueos | Relaciones de bloqueo entre cuentas y política de contacto bidireccional |

El esquema exacto de entidades y el alcance de cada entrega se definen a partir del
backlog acordado con el corrector. Los conceptos iniciales son Usuario, Perfil y,
según la estrategia de seguridad, Sesión y Solicitud de recuperación.

Server Service es dueño de membresías, servidores y canales. User no guarda esas
relaciones como fuente de verdad ni decide los permisos de un miembro dentro de un
servidor. Moderación/Administración originan sus propias decisiones; la aplicación
de un estado de cuenta y la revocación de acceso requieren contratos con User.
Notification gestiona notificaciones; Messaging gestiona el transporte en tiempo real.

### Casos de uso e invariantes a especificar

- Registrar una cuenta: validar los datos y la unicidad de los identificadores de
  acceso definidos en el contrato; nunca almacenar contraseñas en texto plano.
- Consultar/editar perfil: distinguir campos públicos y privados, y permitir cambios
  solo al titular o a un actor explícitamente autorizado.
- Recuperar acceso: solicitudes con expiración y uso único; evitar que el contrato
  revele innecesariamente si una cuenta existe.
- Iniciar/cerrar sesión: respetar el estado de la cuenta y las reglas de expiración
  y revocación que se definan.

Estas son responsabilidades de diseño, no endpoints ni funcionalidades existentes.

Las reglas vigentes de avatares están en [ADR 0008](docs/adr/0008-avatar-upload-family-and-durable-outbox.md)
y [operación de avatares](docs/AVATAR_OPERATIONS.md): vencimiento definitivo, baja por upload_id,
outbox propio recuperable y neutralidad de la baja lógica. Sustituyen las afirmaciones
históricas incompatibles sobre generaciones externas y trabajo pendiente de BIS.

### Perfil de usuario implementado

El módulo sigue [ADR 0007](docs/adr/0007-profile-avatar-domain.md) y su
[guía de arquitectura implementada](docs/PROFILE_ARCHITECTURE.md): dominio con
invariantes, policies, value objects y model services; handlers y wrappers
compatibles con las convenciones locales. Esta adopción no migra las otras áreas.

`UserProfile` es un agregado separado de `User`. Ambos comparten `Username` como
identidad de cuenta, pero `User` no conserva una referencia al perfil. El endpoint y
el agregado de perfil ya usaban username; el cambio de clave de `User` no modifica
su contrato público.

El perfil conserva `username`, alias, descripción, estado y metadata temporal. El
email sigue perteneciendo exclusivamente a `User`: la query de perfil lo incorpora
a su proyección solo cuando el `sub` autenticado coincide con el `Username` propietario.
No se duplica el email en la tabla de perfiles.

El estado del perfil (`ONLINE`, `IDLE`, `DO_NOT_DISTURB`, `HIDDEN`) es el que elige el usuario.
`stateSource` distingue el ausente que el cliente pone por inactividad (`INACTIVITY`) del elegido a
mano (`MANUAL`). Un cambio por inactividad nunca pisa una elección manual, aunque se haya hecho
desde otro dispositivo: el ausente automático solo parte de `ONLINE`, y la vuelta a `ONLINE` solo
deshace un ausente automático. Solo el propietario ve `stateSource`. Cuando el estado cambia, User
publica `users.presence.state-changed.v1` después del commit. Si el usuario está conectado o no lo
resuelve Messaging, que combina ese estado con el WebSocket para calcular lo que ven los demás.

El contrato implementado es `GET /users/api/v1/profiles/{username}`. `username` se
normaliza con espacios exteriores removidos y minúsculas; no representa el alias.
La creación de cuenta crea también su perfil dentro de la misma transacción local.
La migración de perfiles genera perfiles iniciales para las cuentas ya existentes.

### Ejemplo de flujo: editar el propio perfil

1. El cliente solicita el cambio por HTTP a través del Gateway.
2. El adaptador obtiene la identidad autenticada, valida formato y crea un comando.
3. El caso de uso comprueba titularidad y aplica las reglas del dominio.
4. Un puerto de persistencia guarda el cambio en User DB dentro de una transacción.
5. El adaptador devuelve el resultado. Si otros servicios necesitan reaccionar,
   se publica el evento acordado mediante el mecanismo confiable que se defina;
   no se espera a que esos consumidores terminen para responder.

Puertos candidatos según necesidad: consultar/guardar usuarios, obtener la hora,
gestionar credenciales/sesiones, almacenar referencias de avatar y publicar cambios.
Los SDK de identidad, Redis y el broker quedan detrás de adaptadores.

## Decisiones pendientes propias de User

El flujo de avatar persiste intentos independientes y consume confirmaciones asíncronas.
La secuencia por usuario, estados, consistencia y outbox se definen en
[ADR 0003](docs/adr/0003-avatar-upload-attempts.md); contratos en
[AVATAR_EVENTS.md](docs/AVATAR_EVENTS.md). Consulta, eliminación y color se explican
en [AVATAR_API.md](docs/AVATAR_API.md) y el [ADR 0005](docs/adr/0005-avatar-read-delete-fallback.md).
Las miniaturas generadas por BIS se almacenan y sirven por separado, como se describe
en [AVATAR_THUMBNAILS.md](docs/AVATAR_THUMBNAILS.md); el flujo anotado nuevo y la
convivencia con wrappers están en [SPRING_ANNOTATION_MIGRATION.md](docs/SPRING_ANNOTATION_MIGRATION.md).
BIS implementa validación y baja; su despliegue externo debe verificarse aparte.
Las bajas se conservan hasta recibir confirmación de la familia del upload y se
reintentan por ciclos según [ADR 0006](docs/adr/0006-avatar-deletion-confirmations.md).

- Definir autenticación local, proveedor OAuth/OIDC o combinación; emisor y validación
  de tokens, renovación, expiración y revocación. El Gateway y User deben tener
  responsabilidades explícitas y compatibles.
- Definir qué estado de sesión puede perderse y cómo se falla de forma segura si
  Redis no está disponible; la pérdida de Redis no debe reactivar acceso revocado.
- Acordar contratos para suspensión/reactivación con Administración/Moderación,
  notificaciones de recuperación y efectos de baja de cuenta en otros servicios.
- Definir campos y visibilidad del perfil, identificadores únicos y política de
  eliminación/conservación de datos según el alcance acordado.

## Estado y alcance del documento

Esta es la arquitectura objetivo del servicio. La adopción de arquitectura hexagonal
responde a la decisión del equipo para este repositorio. No implica que los casos
de uso, integraciones o estructura de paquetes descritos ya estén implementados.

La base actual conserva `com.discordia.template`, el arranque Spring Boot, la
configuración de seguridad y los endpoints `/livez` y `/readyz`. El README todavía
incluye instrucciones del template. El POM incluye Java 21, Spring Boot 4, JPA,
PostgreSQL, Spring Security, Springdoc, MapStruct, Lombok, Spotless y JaCoCo.
La dependencia OAuth2 Resource Server no constituye por sí sola un flujo completo
de login, emisión o validación de tokens.

## Arquitectura hexagonal

El núcleo contiene reglas de negocio y casos de uso. Los puertos expresan lo que
el núcleo ofrece o necesita; los adaptadores conectan esos contratos con HTTP,
PostgreSQL, RabbitMQ u otros sistemas.

```text
Gateway -> adaptador HTTP -> puerto de entrada -> caso de uso -> dominio
                                                   |
                                              puerto de salida
                                                   ^
                                                   |
                                       adaptador JPA / eventos / API
```

Las flechas del flujo muestran ejecución; la dependencia de código del adaptador
de salida apunta hacia la interfaz del puerto, nunca al revés.

| Parte | Responsabilidad | Dependencias permitidas |
|---|---|---|
| Dominio | Entidades, objetos de valor, invariantes y políticas | Java y su propio dominio |
| Aplicación | Casos de uso, puertos, comandos y resultados internos | Dominio y contratos propios |
| Adaptadores de entrada | Traducir HTTP o eventos a casos de uso | Aplicación y librerías de transporte |
| Adaptadores de salida | Implementar persistencia e integraciones | Puertos, dominio y librerías externas |
| Configuración | Construir y conectar las implementaciones | Todas las partes necesarias para el arranque |

Reglas obligatorias para el código nuevo:

- Dominio no importa Spring, JPA, HTTP, RabbitMQ ni SDK de proveedores. Aplicación
  tampoco usa APIs de infraestructura, con las excepciones de ensamblado y
  generación documentadas en `docs/DEVELOPMENT_GUIDELINES.md`: `@Component`,
  MapStruct y Lombok.
- Un puerto de persistencia es una interfaz del núcleo; no extiende `JpaRepository`.
  Spring Data queda dentro del adaptador de persistencia.
- Las entidades del dominio protegen invariantes. Las entidades JPA representan
  almacenamiento; se mapean explícitamente entre ambos modelos.
- Los DTO HTTP y los payloads de eventos pertenecen a los adaptadores. No se exponen
  entidades JPA ni se pasan objetos del framework al núcleo.
- Los controllers validan formato, convierten datos e invocan puertos de entrada.
  No consultan repositorios directamente.
- La aplicación coordina; las reglas de negocio reutilizables viven en el dominio.
- La configuración inyecta dependencias por constructor. Si un caso de uso necesita
  una transacción, se aplica en su límite mediante configuración o un decorador de
  infraestructura; no se introduce `@Transactional` en el núcleo.
- Crear puertos para necesidades reales. No generar interfaces, clases o carpetas
  vacías solo para completar el esquema.

### Estructura objetivo

La estructura siguiente es una guía para nuevas funcionalidades y refactors
autorizados. Su adopción es incremental según ADR 0004, sin mover historias ajenas.

```text
com.discordia.<servicio>/
  domain/
    model/
    policy/
    port/out/          # puertos de repositorio independientes de infraestructura
    exception/
  application/
    port/in/
    port/out/          # otras capacidades externas requeridas por aplicación
    usecase/
    command/
    result/
  adapter/
    in/web/            # controllers, DTO y traducción de errores
      controller/      # endpoints
      dto/             # contratos HTTP
      mapper/          # traducción dominio <-> DTO
      openapi/         # anotaciones compuestas del contrato
      service/         # model services
      exception/       # traducción de errores a ProblemDetail
    in/messaging/      # consumidores, cuando corresponda
    out/persistence/
      entity/<módulo>/
      repository/<módulo>/  # Spring Data e implementaciones de puertos
      mapper/<módulo>/
    out/messaging/     # publicación de eventos
    out/integration/   # clientes de otros servicios/proveedores
  configuration/
    <módulo>/               # beans y propiedades
    secrets/                # configuración tipada y proveedores de valores
    transactionalWrappers/  # base compartida y wrappers específicos por módulo
```

MapStruct puede usarse en aplicación y adaptadores para mapeos repetitivos, siempre
mediante una interfaz con implementación generada reemplazable. Lombok puede generar
builders y constructores en aplicación. Las anotaciones de persistencia,
serialización y generación de contratos no deben filtrarse al dominio.

## Persistencia y consistencia

- PostgreSQL conserva los datos permanentes del dominio. Cada servicio administra
  su base lógica, credenciales, restricciones y migraciones.
- Las relaciones internas pueden usar foreign keys. Las referencias a otros
  servicios son valores de contrato, sin joins, foreign keys ni cascadas entre bases.
- Redis se reserva para estado temporal, con expiración y política de recuperación.
  No es una segunda fuente de verdad para datos permanentes. Su uso concreto debe
  justificarse antes de agregar una dependencia.
- Avatares e íconos se almacenan externamente; en PostgreSQL se conserva la referencia
  o URL. La integración de almacenamiento se encapsula detrás de un puerto.
- La transacción local debe preservar las invariantes del caso de uso. No mantener
  transacciones de base abiertas mientras se esperan efectos remotos.
- Para actualizaciones concurrentes, definir restricciones y una estrategia de
  concurrencia según la operación antes de implementarla.
- Confirmar datos y publicar un evento son dos operaciones que pueden fallar por
  separado. Antes de depender de eventos para consistencia, decidir y documentar
  un mecanismo confiable, por ejemplo outbox transaccional. No asumir atomicidad
  entre PostgreSQL y RabbitMQ ni prometer entrega exactamente una vez.

## Comunicación y contratos

El contrato asíncrono implementado se documenta en
[`docs/asyncapi/asyncapi.json`](docs/asyncapi/asyncapi.json), con una
[guía de lectura y validación](docs/asyncapi/README.md). Incluye operaciones desde
la perspectiva de User, schemas, ejemplos y topología AMQP por defecto.
Se mantiene junto al código al cambiar contratos; no supone que el lado de los
consumidores externos esté implementado.

El Gateway es el punto de entrada público. HTTP permite devolver al cliente el
resultado de una operación; las consecuencias para otros servicios se propagan
asíncronamente. Una llamada síncrona entre servicios debe justificar su necesidad
de respuesta inmediata en un ADR.

RabbitMQ es el broker previsto. Los nombres, versiones, payloads, exchanges y colas
deben definirse en contratos compartidos antes de implementarlos. Los ejemplos
funcionales de este documento no crean contratos de integración.

Los consumidores deben manejar duplicados y eventos fuera de orden. Definir
identificador de evento, correlación, política de orden/versionado, reintentos
acotados y tratamiento de fallos permanentes. La confirmación de consumo debe
ocurrir después de completar el procesamiento durable correspondiente.

Según las aclaraciones del corrector, el Gateway conserva el proxy WebSocket hacia
Messaging durante toda la conexión. Messaging administra sockets y suscripciones
de negocio. User y Server no implementan ese transporte ni envían eventos al broker
por medio del Gateway.

El ADR de contratos propone OpenAPI 3.1 generado desde código, extracción en CI,
Schemathesis y detección de cambios incompatibles. También propone Problem Details,
422 para validación de esquema, timestamps UTC y versionado de cambios incompatibles.
Estos lineamientos conservan su estado de propuesta; su documentación aquí no
afirma que las verificaciones de CI ya existan. La estrategia de paginación se
debe concretar en cada contrato.

## Seguridad, errores y operación

- El adaptador de seguridad obtiene una identidad autenticada de una fuente
  verificable; los casos de uso reciben un contexto propio con los datos mínimos.
  Nunca confiar en un username enviado por el cliente como prueba de identidad; se
  contrasta con el `sub` de un JWT validado.
- Validar autorización por operación y recurso, además de autenticar.
- Validar forma/tamaño de entrada en el adaptador e invariantes en el dominio.
  Traducir errores del núcleo a respuestas HTTP en el adaptador de entrada.
- Nunca registrar contraseñas, tokens, secretos ni datos personales innecesarios.
  Configurar credenciales mediante variables de entorno o mecanismos de secretos.
- Propagar identificadores de correlación entre HTTP y eventos. Emitir logs
  estructurados, métricas y trazas desde infraestructura, sin acoplar el dominio.
- `/livez` verifica el proceso sin dependencias externas. `/readyz` comprueba las
  dependencias críticas del servicio; actualmente consulta PostgreSQL. Agregar
  comprobaciones solo cuando existan nuevas dependencias críticas.
- El ADR de despliegue propone GCE/Docker Compose, Neon, Upstash, CloudAMQP,
  Google Cloud Storage y Grafana Cloud. Son detalles de infraestructura, no
  dependencias del núcleo ni integraciones ya implementadas.

## Estrategia de pruebas

- **Dominio:** invariantes y transiciones inválidas con pruebas unitarias sin Spring.
- **Aplicación:** casos exitosos, autorización, errores y coordinación usando
  implementaciones falsas o mocks de los puertos.
- **Adaptadores:** persistencia contra PostgreSQL de prueba y traducción de contratos
  HTTP/eventos. Incorporar Testcontainers según el stack aprobado cuando corresponda;
  no asumir que ya está configurado en el template.
- **Integración asíncrona:** duplicados, desorden, reintentos y fallos entre persistir
  y publicar cuando se incorpore mensajería.
- **Dependencias:** revisar que el núcleo no importe infraestructura. Una verificación
  automatizada de arquitectura puede incorporarse mediante una decisión posterior.

Usar Maven Wrapper y conservar Spotless y el umbral JaCoCo del 70% existentes.
El umbral no reemplaza pruebas de las reglas de negocio.

### Verificación del contrato OpenAPI

`docs/openapi/openapi.json` se genera desde el código con
`OpenApiSpecificationExportIntegrationTest` y el CI falla ante cualquier diferencia,
no solo ante breaking changes. Por eso, después de tocar anotaciones de un endpoint
hay que exportar y comparar:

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

## Fuentes y evolución

Referencia local revisada: repo `Discord-Orbs/docs`, commit
`b7bf6b010cb29d1206caeea9d65ae10064e83f5f`.

- [Stack tecnológico — Aprobado](https://github.com/Discord-Orbs/docs/blob/b7bf6b010cb29d1206caeea9d65ae10064e83f5f/adr/STACK-TECNOLOGICO.md).
- [ADR-001: persistencia — Propuesto](https://github.com/Discord-Orbs/docs/blob/b7bf6b010cb29d1206caeea9d65ae10064e83f5f/adr/ADR-001_Estrategia_de_Persistencia_Discordia.md).
- [ADR-002: propiedad de datos — Propuesto](https://github.com/Discord-Orbs/docs/blob/b7bf6b010cb29d1206caeea9d65ae10064e83f5f/adr/ADR-002_Propiedad_de_Datos_Discordia.md).
- [Contratos de API — Propuesto](https://github.com/Discord-Orbs/docs/blob/b7bf6b010cb29d1206caeea9d65ae10064e83f5f/adr/ADR-Contratos_API.md).
- [Despliegue — Propuesto](https://github.com/Discord-Orbs/docs/blob/b7bf6b010cb29d1206caeea9d65ae10064e83f5f/adr/ADR-Deploy_Nube.md).
- [Consigna del proyecto](https://github.com/Discord-Orbs/docs/blob/b7bf6b010cb29d1206caeea9d65ae10064e83f5f/CONSIGA.md).
- Contexto complementario: diagrama C4 de Discordia y aclaraciones del corrector
  del 11 al 13 de septiembre de 2026, suministrados por el equipo.

Los ADR conservan su estado original; esta documentación no los aprueba ni modifica.
Ante diferencias, registrar la decisión en el repo de documentación y actualizar
este documento. En particular, ADR-001 propone PostgreSQL para mensajes y descarta
MongoDB, aunque el diagrama compartido todavía lo muestra.

Cada cambio de responsabilidades, dependencia entre servicios, persistencia o
contrato debe actualizar este documento y, cuando corresponda, su ADR. Para nuevas
funcionalidades, revisar: propietario del dato, invariantes, caso de uso, puertos
necesarios, adaptadores, autorización, transacción, contrato y pruebas.
