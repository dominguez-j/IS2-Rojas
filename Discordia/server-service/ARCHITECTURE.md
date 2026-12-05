# Arquitectura de Server Service

## Dominio y límites

Server Service administra las comunidades de Discordia.

| Responsabilidad propia | Alcance |
|---|---|
| Servidores | Creación, configuración y propiedad |
| Membresías | Incorporación, salida y relación de usuarios con servidores |
| Invitaciones | Condiciones de ingreso, vigencia y uso |
| Canales y categorías | Organización y pertenencia dentro del servidor |
| Roles y permisos locales | Roles de miembros y autorización sobre recursos del servidor, según el diagrama C4 |

Conceptos iniciales: Servidor, Membresía, Invitación, Canal, Categoría, Rol y Permiso.
No representan todavía un esquema de tablas ni obligan a implementar todas las
historias opcionales de la consigna.

User es dueño de cuentas y perfiles; aquí se referencia al usuario mediante su
username normalizado, que coincide con el subject del JWT emitido por Gateway.
Los UUID identifican recursos propios (servidores, canales e invitaciones), no usuarios.
Messaging es dueño de mensajes e historial; Voice coordina sesiones multimedia.
Moderation es dueño de sanciones y Server emite eventos estructurados de moderación
en sus logs. Server conserva sus membresías y aplica los efectos acordados mediante
contratos, sin persistir un registro de auditoría propio. Los roles globales de staff
son distintos de los roles definidos dentro de un servidor.

### Casos de uso e invariantes a especificar

- Crear un servidor y establecer su propietario y membresía inicial de forma
  atómica dentro de Server DB.
- Unirse mediante invitación: validar vigencia/condiciones, autorización de ingreso
  y evitar membresías duplicadas incluso ante solicitudes concurrentes.
- Abandonar/transferir propiedad: preservar un propietario válido y cumplir las
  condiciones de la consigna para la salida del dueño.
- Crear/organizar canales: verificar pertenencia al servidor y permisos del actor;
  una categoría no debe vincular un canal de otro servidor.
- Asignar roles/editar permisos: validar alcance y jerarquía definidos en las
  historias para impedir elevación de privilegios.

Estas son responsabilidades de diseño, no endpoints ni funcionalidades existentes.

### Ejemplo de flujo: crear un servidor

1. El cliente solicita la creación por HTTP a través del Gateway.
2. El adaptador obtiene la identidad autenticada, valida formato y crea un comando.
3. El caso de uso construye el servidor y su membresía inicial, verificando invariantes.
4. Los puertos de persistencia guardan ambos en una única transacción de Server DB.
5. Se devuelve el resultado con su identificador. Si existen consumidores
   interesados, se propaga el evento acordado de forma confiable sin esperar
   a Notificaciones o Métricas.

Puertos candidatos según necesidad: persistencia de servidores, membresías e
invitaciones, consulta de permisos, reloj, publicación de cambios e integraciones
externas. Su diseño debe preservar la unidad transaccional del caso de uso.

## Decisiones pendientes propias de Server

- El diagrama asigna roles y permisos a Server; ADR-002 los agrupa conceptualmente
  con Autorización/Moderación y permite ajustar la distribución. Este documento
  adopta el diagrama como arquitectura objetivo local. Registrar esa distribución
  concreta en la documentación compartida para evitar dos propietarios.
- Acordar cómo Messaging y Voice verifican membresía/permisos y reaccionan a cambios.
  No inventar consultas síncronas, cachés ni eventos sin definir requisitos de
  vigencia y revocación; justificar llamadas síncronas en un ADR.
- El alta de interés por avisos de servidor usa la consulta interna del
  [ADR-02](docs/adr/ADR-02-Autorizacion_Avisos_Servidor.md).
- La eliminación de servidores sigue el [ADR-01](docs/adr/ADR-01-Eliminar_Servidores.md):
  marca lógica sincrónica y baja física asíncrona con jobs, token y lease. Queda acordar
  los efectos de sanciones y baja de usuario con la misma consistencia eventual.
- Definir contratos y reglas exactas de invitaciones, jerarquía de roles y permisos
  por canal según las historias comprometidas, distinguiendo obligatorias y optativas.

## Estado y alcance del documento

Esta es la arquitectura objetivo del servicio. La adopción de arquitectura hexagonal
responde a la decisión del equipo para este repositorio. No implica que los casos
de uso, integraciones o estructura de paquetes descritos ya estén implementados.

La base actual utiliza `com.discordia.server`, con dominio, comandos, puertos,
servicios de aplicación/casos de uso y adaptadores HTTP/JPA. Implementa servidores,
canales, categorías (creación, renombrado, orden y agrupación de canales), membresías,
el ingreso por invitación y los roles locales de servidor (CRUD de roles, asignación a
miembros y filtrado de miembros por rol), además de `/livez` y `/readyz`. La administración
de categorías, la organización de canales y la gestión de roles se autorizan exigiendo ser
propietario del servidor. La agrupación de canales para el sidebar (`GET
/servers/{id}/channels/grouped`) viaja además con los permisos efectivos del viewer por
canal, netos del silencio temporal, para que la UI bloquee el composer sin consultas extra.

Los roles locales se modelan en `roles` (nombre y color únicos por servidor, posición para
el orden) y `members_roles` (asignación de un rol a un miembro). `members_roles` incluye
`server_id` en su clave primaria y su FK a `server_members (server_id, username)`: sin él no
se podría garantizar que el miembro y el rol pertenezcan al mismo servidor, porque una
membresía se identifica por esa clave compuesta y no solo por `username`. El borrado es
lógico en ambas tablas, y como la asignación dada de baja sigue ocupando su clave primaria,
reasignar un rol previamente quitado reactiva la fila en lugar de insertar otra.

La gestión de roles se autoriza con el permiso `manage_roles` y la jerarquía que define
`position` (más alta = más arriba; `@everyone` no cuenta). Para impedir la elevación de
privilegios, quien no es propietario solo puede:

- editar roles que no estén por encima de su rol más alto, y al reordenar no dejar ningún rol
  a la par ni por encima de ese rol (el propio solo puede bajar);
- asignar o quitar roles que estén estrictamente por debajo de su rol más alto;
- conceder o quitar `administrator` (al editar un rol, o al asignar o quitar un rol que lo
  tiene) si ya es administrador.

El propietario está por encima de cualquier rol y no tiene estas restricciones.
El POM incluye Java 21, Spring Boot 4, JPA,
PostgreSQL, Spring Security, Springdoc, MapStruct, Lombok, Spotless y JaCoCo.
OAuth2 Resource Server valida tokens HS256 emitidos por Gateway, su emisor,
vigencia y el username canónico del subject. Server no emite tokens ni implementa login.
La migración de identidad se detalla en [USERNAME-IDENTITY.md](docs/USERNAME-IDENTITY.md).
Hay dependencias Spring/transaccionales preexistentes en aplicación: esta migración
conserva esa estructura sin extenderlas al nuevo modelo de identidad ni refactorizar
funcionalidades ajenas.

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

- Dominio y aplicación no importan Spring, JPA, HTTP, RabbitMQ ni SDK de proveedores.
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

La estructura siguiente es una guía para nuevas funcionalidades; esta PR no mueve
las clases existentes ni renombra el paquete del template.

```text
com.discordia.<servicio>/
  domain/
    model/
    policy/
    exception/
  application/
    port/in/
    port/out/
    usecase/
    command/
    result/
  adapter/
    in/web/            # controllers, DTO y traducción de errores
      controller/      # endpoints
      dto/             # contratos HTTP
      mapper/          # traducción dominio <-> DTO
      openapi/         # anotaciones compuestas del contrato
      exception/       # traducción de errores a ProblemDetail
    in/messaging/      # consumidores, cuando corresponda
    out/persistence/   # entidades JPA, Spring Data y mappers
    out/messaging/     # publicación de eventos
    out/integration/   # clientes de otros servicios/proveedores
  configuration/       # beans, seguridad, transacciones y observabilidad
```

MapStruct puede usarse en los adaptadores para mapeos repetitivos. Las anotaciones
de persistencia, serialización y generación de contratos no deben filtrarse al dominio.

## Persistencia y consistencia

- PostgreSQL conserva los datos permanentes del dominio. Cada servicio administra
  su base lógica, credenciales, restricciones y migraciones.
- Las relaciones internas pueden usar foreign keys. Las referencias a cuentas usan
  username; los UUID se reservan para recursos propios. No hay joins, foreign keys
  ni cascadas entre bases de distintos servicios.
- Flyway V3 reemplaza el propietario UUID por `owner_username` después de vaciar
  servidores y sus tablas dependientes. V4 completa la conversión de membresías y
  auditoría a username. V6 agrega roles y sus asignaciones. V12 agrega las solicitudes
  de transferencia de propiedad, con una sola pendiente por servidor. V22 agrega los
  silencios temporales (`server_mutes`) y el permiso `mute_members`; el silencio revoca
  `send_messages`, desde V23 también `connect` y desde V36 `add_reactions`, hasta `muted_until`, incluso si un
  override de canal lo vuelve a otorgar (la autorización por canal re-aplica el silencio
  después de resolver los overrides), y se resuelve de forma perezosa, sin job de expiración.
  V23 agrega el permiso `connect`: habilita conectarse a los canales de voz y `@everyone`
  lo recibe por defecto (backfill para los servidores existentes), de modo que Voice
  Service lo exige por canal con la misma autorización interna que Messaging.
  V36 agrega el permiso `add_reactions`, que Messaging exige para reaccionar a un mensaje.
  `@everyone` y los roles nuevos lo reciben por defecto, y la migración se lo da a todo rol
  (y a todo override de canal) que ya tenía `send_messages`, para conservar el acceso actual.
  V24 agrega las palabras prohibidas (`server_blocked_words`): una lista por servidor que
  se reemplaza completa (PUT) y que la autorización interna por canal adjunta a la respuesta,
  de modo que Messaging bloquea el envío de los mensajes que las contienen como palabra
  completa, sin una ida y vuelta extra. Todo servidor recibe una única vez la lista del
  diccionario español de `com.modernmt.text:profanity-filter` (con fallback a inglés); los
  servidores existentes se backfillean al arrancar y el propietario puede quitarla o ampliarla
  desde los ajustes. Messaging compara sin distinguir acentos ni variantes leet (`h0la`,
  `hol4`, `h0l4`).
  V25 y V26 habían agregado un registro persistido de auditoría de moderación. V33 elimina la
  tabla, pero conserva el permiso `view_audit_log`: ahora autoriza la consulta del registro que
  server-service obtiene desde Loki. Cada acción relevante emite un evento estructurado
  (`event=moderation_action`) con servidor, actor, acción, objetivo y momento: sanciones de
  miembros, acciones sobre roles, creación y borrado de canales, actualización del servidor,
  cambios en palabras prohibidas, reportes y transferencias de propiedad. En GCP, Alloy envía los
  logs a Loki local o Grafana Cloud. En Azure no hay Alloy (los logs de la container app van a
  Log Analytics): con `LOKI_PUSH_ENABLED=true` el servicio manda cada evento directo a Loki con
  la misma línea y etiqueta. `GET /servers/{id}/audit-log` los consulta con una ventana
  configurable (`LOKI_AUDIT_LOOKBACK_SECONDS`) y los devuelve de más reciente a más viejo.
  V27 agrega los reportes de moderación (`server_reports`) y el permiso `manage_reports`: cualquier
  miembro reporta un mensaje o un usuario con un motivo, y los moderadores los ven y los resuelven.
  El reporte de mensaje guarda el id como referencia opaca (el contenido es de Messaging) junto con
  un extracto/contexto capturado al reportar; el de usuario valida que el objetivo sea miembro. Un
  índice único parcial rechaza un reporte pendiente duplicado del mismo reporter sobre el mismo
  contenido, y deja de contar al resolverlo o descartarlo.
  V37 agrega el ícono del servidor (`server_icon_uploads` y `server_icon_file_deletions`), con
  el mismo flujo que los emojis y que la foto de perfil de User Service. El cliente pide una URL
  firmada (solo el propietario, igual que editar el servidor) y sube el archivo a
  `pending/server-icons/<uploadId>`. BIS lo valida, genera la miniatura y avisa cada resultado.
  Cada carga es un intento con su propio `uploadId`, y el ícono vigente cambia recién cuando uno
  se aprueba. Si dos cargas se aprueban fuera de orden, gana la que se pidió última. Un índice
  único parcial impide dos íconos seleccionados por servidor. Quitar el ícono también cancela las
  cargas pendientes, para que una aprobación tardía no lo vuelva a poner. El recorte se guarda
  como el del avatar: dimensiones declaradas y un círculo en escala de 10.000. Los archivos de
  cada intento rechazado, vencido, cancelado, reemplazado o de un servidor borrado se piden borrar
  a BIS por outbox (`ServerIconObjectsDeletionRequested.v1`) y se reintentan hasta su
  confirmación.
  Ninguna migración ni consulta de negocio accede directamente a datos de User Service.
- Los tipos de columna deben coincidir con los que espera la entidad JPA: el servicio
  usa `ddl-auto: validate`, que rechaza diferencias como `smallint` frente a un
  atributo `int`. Las pruebas usan H2 con Flyway deshabilitado y `create-drop`, así que
  no detectan divergencias de esquema; una migración debe verificarse contra PostgreSQL.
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

La transferencia de propiedad requiere una solicitud del propietario a otro miembro.
El destinatario puede aceptarla o rechazarla; hasta que acepta, el propietario no
cambia. La respuesta bloquea la solicitud y actualiza su estado y el servidor en
una misma transacción. El propietario anterior conserva su membresía. Los endpoints
de solicitudes pendientes y respuestas se documentan en el contrato OpenAPI.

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
de negocio. User y Server no implementan ese transporte.

Server publica eventos de dominio al broker directamente (sin pasar por el Gateway)
mediante un outbox transaccional en PostgreSQL: la fila de `outbox_events` se guarda
en la misma transacción que el cambio de negocio y un publicador programado la envía
con publisher confirms. El primer contrato implementado es `ChannelDeleted.v1` hacia
Messaging (exchange `server.events`, routing key `channel.deleted.v1`), documentado
en `docs/CHANNEL-DELETED-EVENT.md`.

Con BIS, el servicio de imágenes, Server consume por colas propias con DLQ los resultados
de validación de emojis (`emoji.events`) y de íconos (`server-icon.events`: validación,
miniatura y confirmación de bajas). Pide las bajas de archivos por outbox a
`emoji.commands` y `server-icon.commands`. Los contratos son de BIS
(`contracts/asyncapi.yaml` en su repositorio).

El ADR de contratos propone OpenAPI 3.1 generado desde código, extracción en CI,
Schemathesis y detección de cambios incompatibles. También propone Problem Details,
422 para validación de esquema, timestamps UTC y versionado de cambios incompatibles.
Estos lineamientos conservan su estado de propuesta; su documentación aquí no
afirma que las verificaciones de CI ya existan. La estrategia de paginación se
debe concretar en cada contrato.

## Seguridad, errores y operación

- El adaptador de seguridad obtiene una identidad autenticada de una fuente
  verificable; los casos de uso reciben un contexto propio con los datos mínimos.
  Nunca confiar en un identificador enviado por el cliente como prueba de identidad.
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
`OpenApiSpecificationExportIntegrationTest`. Un cambio en las anotaciones de un
endpoint altera ese archivo, así que agregar o quitar una respuesta, cambiar una
descripción o el esquema de seguridad es un cambio de contrato. Después de tocar
anotaciones hay que exportar y comparar:

```bash
./mvnw -Djacoco.skip=true -Dtest=OpenApiSpecificationExportIntegrationTest \
  -Dopenapi.output=target/openapi.json test
```

La comparación debe hacerse sobre el JSON parseado. Un `diff` de líneas también
sirve: `.gitattributes` normaliza los finales de línea, así que el spec versionado
y el generado tienen el mismo formato.

El job `contract` del CI ejecuta esa comparación con `oasdiff` y falla ante
cualquier diferencia, no solo ante breaking changes. Localmente se reproduce con
`./scripts/ci-local.sh contract`.

La convención de las anotaciones del contrato y la traducción de errores están en
[DEVELOPMENT_GUIDELINES.md](docs/DEVELOPMENT_GUIDELINES.md).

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
