# Arquitectura implementada de perfiles y avatares

Esta guía es la referencia para modificar este módulo, conforme al
[ADR 0007](adr/0007-profile-avatar-domain.md). Otros módulos pueden conservar
temporalmente convenciones distintas.

## Organización y dirección de dependencias

Rutas relativas a `src/main/java/com/discordia/user`:

| Lugar | Responsabilidad |
|---|---|
| `domain/model` | Entidades: perfil, intento, preferencias y obligación de baja; transiciones e invariantes |
| `domain/model/valueObject` | Valores por igualdad: texto, metadata, referencia GCS, resultado y estados |
| `domain/policy/profile`, `domain/policy/avatar` | Comprobaciones puras usadas por modelos y servicios |
| `domain/modelService/profile`, `domain/modelService/avatar` | Reglas entre modelos, con interfaz e implementación, sin I/O |
| `domain/port/out` | Puertos de persistencia del módulo |
| `application/command/<operación>` | Comando, interfaz de handler e implementación |
| `application/query/<operación>` | Lectura, interfaz de handler e implementación |
| `application/service` | Coordinación de acceso y registro de bajas mediante puertos |
| `application/usecase/avatar` | Coordinación de lotes; contratos en `application/port/in` |
| `application/port/out` | Firma y generación del comando outbox; no SDK ni broker en el núcleo |
| `adapter/in/web` | Controller, model service de transporte, DTO y traducción |
| `adapter/in/messaging` | Listeners, parseo, consumo/ACK y programación de jobs |
| `adapter/out/persistence/{entity,repository,mapper}/{profile,avatar}` | JPA y traducción explícita al dominio |
| `configuration/{profile,avatar}` | Composición de beans y parámetros |
| `configuration/transactionalWrappers/{profile,avatar}` | Transacciones de base, fuera del núcleo |

Dominio depende únicamente de Java, sus modelos y Lombok cuando corresponde.
Aplicación depende del dominio y sus puertos; admite las anotaciones de composición
y MapStruct acordadas en las guías generales. No importa adaptadores,
configuración, JPA ni transacciones. Infraestructura depende del núcleo.

## Cómo seguir una operación

HTTP entra por `UserProfileController` y `UserProfileModelService`.
Este último traduce identidad y DTO a commands/queries y sus resultados a HTTP;
no selecciona imágenes ni implementa invariantes.
Los listeners traducen mensajes y llaman handlers; los jobs solo comprueban
habilitación y delegan un lote de hasta 100 elementos al caso de uso.

Un handler consulta mediante puertos, invoca el dominio y guarda.
`ProfileVisibilityService` decide si una proyección puede incluir email.
`ProfileOwnerPolicy` exige titularidad para editar.
`UserProfile` aplica los cambios y valida todos los valores antes de alterar
su estado; una fecha ausente no deja una modificación parcial.
`ProfileStatusText` exige como máximo 64 caracteres y conserva el texto sin
normalizar; una cadena vacía lo borra explícitamente.

`AvatarSelectionService` decide el efecto de una validación usando el intento,
el vigente y la marca de cancelación. El handler mantiene el bloqueo, consulta el
inbox, persiste el resultado y registra los efectos en una misma transacción.
`AvatarCleanupService` registra baja y outbox; el adaptador de mensajería solo
traduce la solicitud al payload de avatar_outbox. Su poller propio publica con reservas
recuperables. El publicador compartido conserva los otros flujos y excluye bajas de avatar.

## Transacciones y límites

La creación de perfil sigue participando de la transacción existente de alta de
cuenta. La edición usa `TransactionalUpdateUserProfileCommandHandler`.
Los wrappers de avatar mantienen sus límites y bloqueos.
La firma GCS y publicación al broker no se incorporan a esas transacciones.
Mantenimiento consulta IDs fuera de una transacción larga y ejecuta cada handler
transaccional por separado.

BIS valida y gestiona objetos; users-service conserva perfiles, intentos y selección.
La integración vigente es GCS/Pub/Sub hacia BIS y eventos por LavinMQ hacia este
servicio. La implementación externa no acredita que esté desplegada.

La baja lógica conserva imágenes; no se implementa un bucket de recuperación.

El recorte visual pertenece al intento de avatar y se guarda en `avatar_uploads`.
`AvatarCrop` valida dimensiones declaradas y geometría mediante `AvatarCropPolicy`.
El PATCH de perfil coordina su edición con aprobación y baja mediante el mismo
bloqueo por propietario; no modifica GCS ni publica eventos. Contrato y unidades:
[recorte visual](AVATAR_CROP.md).
La baja lógica no altera la selección de aprobaciones ni cancela validaciones.
Una cancelación explícita o el vencimiento definitivo registran la baja por upload_id,
incluso sin resultado ni generaciones. BIS resuelve internamente la familia física.
El plazo sigue siendo 24 horas desde el vencimiento de la URL por defecto; no hay
gracia posterior. Ver [ADR 0008](adr/0008-avatar-upload-family-and-durable-outbox.md).

## Verificación y evolución

Mantener tests de modelos, políticas mediante construcción de valores, servicios
de dominio, handlers y adaptadores. Los wrappers tienen tests de commit y rollback
con proxy Spring. `ProfileArchitectureTest` impide dependencias hacia afuera.
Los tests existentes de HTTP, concurrencia, inbox/outbox y contratos siguen siendo
la referencia de compatibilidad. No migrar cuentas ni el publicador compartido al
trabajar sobre este módulo.

## Nombres y Javadoc del módulo

Las interfaces y sus métodos se documentan en español. Cada contrato indica la
etapa del flujo, las comprobaciones concretas, el estado que devuelve o guarda,
las precondiciones transaccionales y los efectos que corresponden al llamador.
Los nombres identifican la tarea, aunque sean extensos; evitar `select`,
`run`, `decision` o `current` cuando esconden qué operación o dato representan.

Por ejemplo, `applyValidationResultAndDetermineCurrentAvatar` incorpora el
resultado recibido de BIS y determina el retiro del avatar anterior.
`recordAvatarDeletionAndEnqueueRequest` registra la obligación y el comando
outbox en la transacción llamadora. `validationResultReceivedAt` es la hora obtenida
después de bloquear al propietario, usada para aplicar el límite de confirmación.

El reloj de aplicación se declara una sola vez en `TimeConfiguration`, como bean
`clock` con zona UTC. Los flujos reciben ese único `Clock` por tipo, sin qualifiers
ni dependencia del nombre de sus variables. La configuración de perfiles no
declara otro reloj. Los tests unitarios pueden construir los componentes con un
`Clock.fixed` para controlar el tiempo sin modificar la configuración de producción.

Estas convenciones se aplican al módulo de perfiles y avatares; no exigen
renombrar operaciones de otras áreas del servicio.
