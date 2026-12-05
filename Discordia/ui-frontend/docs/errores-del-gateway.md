# Errores del gateway: cómo se traducen en el cliente

> Tabla canónica excepción → estado → mensaje en español. El `detail` del backend
> (`ProblemDetail`, RFC 9457) nunca se muestra al usuario: es inglés y técnico
> (`"User ana is banned from server <uuid>"`). El cliente traduce por `status`.

Los microservicios (`server-service`, `user-service`) responden con `ProblemDetail`
(RFC 9457). Su `detail` es **en inglés y técnico** —el baneo al unirse dice
`"User ana is banned from server <uuid>"`—, así que **el cliente nunca muestra el
`detail`**: se apoya solo en `status` y traduce con errores de dominio en español.

Esta tabla es el contrato entre ambos lados. Cuando el backend agrega una excepción,
se actualiza acá: es lo que evita que cada repository invente su propio criterio.

La excepción a "el cliente traduce por `status`" es cuando **dos causas distintas
comparten estado y piden mensajes distintos**: ahí el `status` no alcanza y se
mira el `type` del `ProblemDetail` (RFC 9457). Son tres casos:

| `type` | Estado | Significado |
|---|---|---|
| `urn:discordia:problem:member-hierarchy-violation` | 403 | Moderar a alguien con rol igual o superior |
| `urn:discordia:problem:role-hierarchy-violation` | 403 | Mover un rol por encima del propio |
| `urn:discordia:problem:administrator-self-revocation` | 409 | Quitarse `administrator` del propio rol |
| `urn:discordia:problem:default-role-deletion` | 409 | Borrar el rol configurado como rol por defecto |

Los cuatro están declarados en `contracts` (`MEMBER_HIERARCHY_VIOLATION_TYPE`,
`ROLE_HIERARCHY_VIOLATION_TYPE`, `ADMINISTRATOR_SELF_REVOCATION_TYPE`,
`DEFAULT_ROLE_DELETION_TYPE`) y se comparan con `isMemberHierarchyViolation`,
`isRoleHierarchyViolation`, `isAdministratorSelfRevocation` e
`isDefaultRoleDeletion`.

## Fuente de verdad en código

| Capa | Dónde | Qué hace |
|---|---|---|
| Piso común | `packages/contracts/src/httpErrors.ts` (`describeHttpStatus`) | Traduce cualquier estado a español. Es el piso: cubre 400, 401, 403, 404, 409, 415, 422, 423, 500, 502, 503. |
| Caso con significado propio | `features/<feature>/model/*Errors.ts` | Error de dominio en español, con prioridad sobre el piso común. |

Regla al agregar un caso: si dos operaciones comparten estado pero significan cosas
distintas, hace falta un error de dominio (el 403 es "no sos dueño" en una operación y
"estás baneado" en otra). Si el estado ya se explica solo, alcanza `describeHttpStatus`.

## server-service

Mapeo extraído de `DomainExceptionHandler` y `GlobalExceptionHandler`.

| Excepción | Estado | Significado | Caso en el cliente |
|---|---|---|---|
| `MemberBannedFromServerException` | 403 | Baneado del servidor al que intenta unirse | `InvitationBannedError` (joinServer) |
| `ServerAccessDeniedException` | 403 | No es el dueño del servidor | `ServerAccessDeniedError` |
| `InvitationNotFoundException` | 404 | El token no existe | `InvitationUnavailableError` |
| `InvitationUnavailableException` | 404 | Vencida, revocada o sin usos | `InvitationUnavailableError` |
| `MemberBannedFromServerException` (moderación) | 403 | Baneo vigente | `MemberModerationError` |
| `MemberAlreadyBannedException` | 409 | Ya está baneado | `MemberModerationError` |
| `MemberHierarchyViolationException` | 403 (`type` propio) | El objetivo tiene un rol igual o superior | `MemberModerationError` (mensaje de jerarquía) |
| `RoleHierarchyViolationException` | 403 (`type` propio) | El rol a mover está por encima del propio | `RoleHierarchyViolationError` |
| `AdministratorSelfRevocationException` | 409 (`type` propio) | Quitarse `administrator` del propio rol | `AdministratorSelfRevocationError` |
| `DefaultRoleDeletionException` | 409 (`type` propio) | Borrar el rol configurado como rol por defecto | `DefaultRoleDeletionError` |
| `OwnerCannotBeRemovedFromServerException` | 409 | No se puede expulsar al dueño | `MemberModerationError` |
| `EveryoneRoleProtectedException` | 409 | `@everyone` es inmutable | `RoleAccessDeniedError` |
| `MemberRoleAlreadyAssignedException` | 409 | El miembro ya tiene el rol | `MemberRoleAlreadyAssignedError` |
| `RoleAlreadyExistsException` | 409 | Ya existe un rol con ese nombre | `RoleNameAlreadyExistsError` |
| `ChannelAlreadyExistsException` | 409 | Ya existe un canal con ese nombre | *genérico (falta)* |
| `CategoryAlreadyExistsException` | 409 | Ya existe una categoría con ese nombre | *genérico (falta)* |
| `ServerAlreadyExistsException` | 409 | Ya tenés un servidor con ese nombre | *genérico (falta)* |
| `ServerNotFoundException` | 404 | El servidor no existe o no es visible | `ServerAccessDeniedError` |
| `ChannelNotFoundException` | 404 | El canal no existe | *genérico (falta)* |
| `CategoryNotFoundException` | 404 | La categoría no existe | *genérico (falta)* |
| `MemberNotFoundException` | 404 | No es miembro del servidor | `MemberModerationError` |
| `BanNotFoundException` | 404 | No hay ban para ese usuario | `MemberModerationError` |
| `RoleNotFoundException` | 404 | El rol no existe | *genérico (falta)* |
| `MemberRoleNotAssignedException` | 404 | El miembro no tiene ese rol | *genérico (falta)* |
| `InvalidUsernameException` | 422 | Nombre de usuario inválido | *genérico (falta)* |
| `RoleNameInvalidException` | 422 | Nombre de rol inválido | *genérico (falta)* |
| `RoleColorInvalidException` | 422 | Color de rol inválido | *genérico (falta)* |
| `RoleServerMismatchException` | 422 | El rol no es de este servidor | *genérico (falta)* |
| `CategoryNameInvalidException` | 422 | Nombre de categoría inválido | *genérico (falta)* |
| `CategoryServerMismatchException` | 422 | La categoría no es de este servidor | *genérico (falta)* |
| `PermissionInvalidException` | 422 | Permiso desconocido | *genérico (falta)* |
| Validación de Bean Validation | 422 | Body inválido | *validación local con Zod* |
| `DataIntegrityViolationException` | 409 | Choque de datos no previsto | *genérico (falta)* |
| `MessageDeletionFailedException` | 502 | Messaging no confirmó el borrado al resolver un reporte; no se aplicó ninguna acción y el reporte sigue pendiente | `MemberModerationError` (resolveReportWithActions) |

## user-service

Mapeo extraído de `IdentityExceptionHandler`, `UserExceptionHandler`,
`UserProfileExceptionHandler` y `DevicePinExceptionHandler`.

| Excepción | Estado | Significado | Caso en el cliente |
|---|---|---|---|
| `InvalidCredentialsException` | 401 | Credenciales inválidas | `InvalidLoginCredentialsError` |
| `InvalidFederatedIdentityException` | 401 | Identidad federada inválida | `GoogleLoginRejectedError` |
| `FederatedProviderUnavailableException` | 502 | Google no disponible | `GoogleLoginUnavailableError` |
| `DevicePinLockedException` | 423 | PIN bloqueado tras 5 intentos | `PinLockedError` |
| `UserAlreadyExistsException` | 409 | Email o username ya registrados | `EmailAlreadyExistsError` / `UsernameAlreadyExistsError` |
| `UserNotFoundException` | 404 | El usuario no existe | `UserNotFoundError` |
| `ProfileNotFoundException` | 404 | El perfil no existe | `ProfileNotFoundError` |
| `UserAccessDeniedException` | 403 | Sin permiso sobre ese recurso | *genérico (falta)* |
| `EmptyUsernameException` / `InvalidUsernameException` | 422 | Username inválido o vacío | *validación local con Zod* |
| `InvalidRecoveryTokenException` | 400 | Token de recuperación inválido | *genérico (falta)* |

## Pendiente

- **22 excepciones de `server-service` y 7 de `user-service` caen en mensaje genérico.**
  Las marcadas arriba como *falta* son las que el usuario ve como "No se pudo …".
- Las validaciones que el cliente ya hace con Zod (`register`, `forgot-password`,
  categorías, canales) no necesitan traducción: el backend nunca llega a responder.
- Cuando el backend sume una excepción, la fila nueva va acá **y** con su error de
  dominio o con la nota de que el piso común alcanza.
