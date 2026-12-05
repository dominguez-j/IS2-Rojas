# ADR 0007: dominio y aplicación de perfiles y avatares

Estado: aceptado por instrucción del usuario.

Las reglas de vencimiento, selección con propietario inactivo y baja por generaciones
de este ADR quedan sustituidas por [ADR 0008](0008-avatar-upload-family-and-durable-outbox.md).
La estructura de entidades, value objects y servicios de modelo se conserva.

## Decisión y alcance

Perfiles y avatares comparten las convenciones de DDD y arquitectura hexagonal de
este servicio. La adopción queda limitada a esta área; cuentas, identidad,
recuperación, PIN y 2FA conservan su estructura. No se replica toda la cadena de
fachadas y delegadores de BIS.

El dominio distingue entidades con identidad y transiciones (`UserProfile`,
`AvatarUpload`, `AvatarSettings`, `AvatarDeletion`) de valores inmutables
(`Alias`, `Description`, `ProfileMetadata`, `ProfileStatusText`,
`AvatarObject`, `AvatarValidation` y los enums de estado).
Un record puede representar una entidad inmutable si conserva identidad y
operaciones de negocio; su uso no convierte una transición en responsabilidad
del handler. Los valores viven en `domain/model/valueObject`.

Las policies puras en `domain/policy/profile` y `domain/policy/avatar` validan
construcción y reglas locales. Los constructores siempre ejecutan las comprobaciones.
Los model services del dominio tienen interfaz e implementación en
`domain/modelService/<módulo>`: selección entre intentos y visibilidad de email.
No consultan repositorios, no persisten y no reciben SDK, DTO ni configuración Spring.

Aplicación conserva commands/queries con sus handlers por operación.
Los use cases combinan operaciones; los servicios coordinan capacidades mediante
puertos. La obligación de baja y su comando outbox se registran desde
`AvatarCleanupService`, dentro de la transacción del handler llamador.
Los jobs delegan la exploración acotada de lotes a `AvatarMaintenanceUseCase`;
cada comando conserva su propio wrapper, bloqueo y revalidación.

La persistencia de perfiles se organiza en `entity/profile`,
`repository/profile` y `mapper/profile`, igual que avatar. Su puerto está en
`domain/port/out`. Los adaptadores web conservan sus model services de traducción:
ese nombre histórico no los convierte en servicios de dominio.
Las transacciones quedan en `configuration/transactionalWrappers/<módulo>`.
La composición específica de perfil está en `configuration/profile`.

## Conservación de imágenes y compatibilidad

La baja lógica de una cuenta no solicita eliminar sus imágenes. Una aprobación
tardía de un propietario inactivo conserva sus referencias como
`EXPIRED/OWNER_INACTIVE`, sin generar una obligación física por ese motivo.
El avatar vigente no se modifica por este refactor al eliminar la cuenta.
Un movimiento recuperable a otro bucket queda fuera del alcance.
DELETE de avatar, rechazos y reemplazos conservan sus efectos explícitos.

No cambian rutas HTTP, JSON, exchanges, routing keys, generaciones ni migraciones.
La selección conserva el orden por secuencia, inbox, bloqueo de propietario y
atomicidad de estado/baja/outbox. Los intentos sin generación conocida siguen
necesitando una decisión de contrato independiente.

## Motivos y verificación

Se reutilizan modelos y convenciones actuales sin trasladar a perfiles los
workers, tareas o validación de contenido de BIS. Las reglas pueden probarse
sin Spring; los wrappers se comprueban mediante sus proxies reales.
Las pruebas de arquitectura protegen la dirección de dependencias del módulo.

Ver [guía del módulo](../PROFILE_ARCHITECTURE.md),
[ADR 0004](0004-organization-of-domain-and-infrastructure.md) y
[flujo de avatares](../AVATAR_FLOW.md).
