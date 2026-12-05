# Arquitectura de Discordia Frontend

## Objetivo

`discordia-frontend` es un monorepo que contiene una **única aplicación universal** (web, Android e iOS) construida con Expo, Expo Router, React Native, React Native Web y TypeScript. Reemplaza a los repos anteriores `discordia-react-mobile` (React Native CLI + React Navigation) y `react-web-template` (Vite + React Router), que se conservan como referencia histórica y no se modifican.

## Decisiones principales

- **Expo SDK 57** como base del tooling. Reemplaza React Native CLI y Vite.
- **Expo Router** (file-based routing) reemplaza React Navigation y React Router.
- **npm workspaces** para organizar el monorepo.
- **MVVM** como patrón principal de separación de responsabilidades dentro de cada feature.
- **Organización feature-first** como estrategia de carpetas.
- **Resolución por plataforma** (`.web.ts` / `.native.ts`) como equivalente a macros de preprocesador.
- **Sin store global**: `Context` + hooks alcanza para el estado de sesión.

## Estructura del monorepo

```text
discordia-frontend/
├── apps/
│   └── client/                 # App Expo universal (web + android + ios)
│       └── src/
│           ├── app/            # Rutas de Expo Router y composición raíz
│           ├── features/       # Features organizadas por funcionalidad
│           └── shared/         # Utilidades y componentes compartidos entre features
│               ├── activity/   # Suscripción a actividad del usuario
│               ├── categories/  # Categorías locales (mock de endpoint pendiente)
│               ├── components/ # Componentes UI compartidos (ChannelIcon)
│               ├── format/      # Formateo (memberSince)
│               ├── hooks/       # Hooks compartidos (useHomeLayout, useSubmitError)
│               ├── layout/     # Hooks de layout (useIsCompactLayout)
│               ├── utils/      # Helpers de dominio (memberState)
│               └── validation/ # Validaciones (passwordStrength)
├── packages/
│   ├── api-client/             # Cliente HTTP con refresh automático
│   ├── contracts/              # Contratos, DTOs, errores y validaciones
│   ├── auth/                   # Sesión, AuthProvider y almacenamiento de tokens
│   ├── config/                 # Entorno y configuración (EXPO_PUBLIC_*)
│   └── design-system/          # Tokens y componentes compartidos
├── docs/                       # Documentación de arquitectura y entorno
├── AGENTS.md                   # Instrucciones para agentes de IA
├── tsconfig.base.json          # Configuración TS compartida
└── package.json                # Workspaces y scripts raíz
```

## Dependencias entre paquetes

```text
apps/client
   │
   ├── @discordia/auth ──────────► @discordia/api-client
   │        │                            │
   │        │                            ├── @discordia/contracts (tipos)
   │        │                            └── @discordia/config (base URL)
   │        └─────────────────────► @discordia/contracts
   │                                      │
   ├── @discordia/design-system ─────────┘ (tokens + componentes)
   ├── @discordia/contracts
   └── @discordia/config
```

Reglas:

- Los paquetes no dependen entre sí de forma circular. `api-client` no conoce `auth`.
- `contracts` y `config` son paquetes hoja (sin dependencias internas).
- `auth` crea el `ApiClient` y le inyecta el `TokenStore`; `api-client` recibe `onUnauthorized` para avisar a `auth` cuándo limpiar la sesión.
- Los **módulos nativos** que deben coincidir con el SDK de Expo (`expo-blur`, `@expo/vector-icons`) se declaran como `peerDependencies` de `design-system` y como `dependencies` de `apps/client`. Si el paquete los declara como dependencias propias, npm resuelve un árbol distinto al de Expo y el `npm install` falla con `ERESOLVE`.

## MVVM dentro de cada feature

Cada feature conserva la separación del repositorio mobile original:

```text
View ────────────► ViewModel ────────────► contratos/modelos
                    (useXViewModel)              ▲
                                                 │
                                          Data (adaptadores)
```

```text
src/features/<feature>/
├── model/        # tipos de dominio, contratos de repository, validación
├── data/         # implementaciones HTTP de los repositories
├── viewmodel/    # hooks useXViewModel
├── view/         # pantallas y componentes visuales
└── __tests__/    # tests enfocados
```

- La **View** no hace `fetch` ni accede al almacenamiento.
- El **ViewModel** coordina el estado de pantalla y consume un contrato de repository.
- La **Data** implementa ese contrato y encapsula HTTP (a través del `ApiClient`).
- Los ViewModels reciben el repository por parámetro; la composición ocurre en la ruta de Expo Router (equivalente a los antiguos `LoginRoute`/`RegisterRoute`).
- Las carpetas de arriba son el patrón de referencia, no un requisito por
  feature: una puede quedarse sin `model/` o `viewmodel/` cuando esas piezas no
  le pertenecen. `profile` es el caso: su `useUserProfileViewModel` vive en
  `design-system` porque lo comparten Home y el modal del perfil propio. El
  layout raíz compone `ProfileProvider` y su repositorio cuando `AuthProvider`
  conoce el username; el modal recibe el ViewModel desde ese proveedor.

### Composición raíz

Las rutas (`src/app/*.tsx`) son el *composition root*: obtienen `useAuth()`, construyen el repository real y lo inyectan en la pantalla:

```tsx
// src/app/login.tsx
const {signIn} = useAuth();
const repository = useMemo(() => new HttpLoginRepository(signIn), [signIn]);
```

El layout raíz (`src/app/_layout.tsx`) compone los providers transversales: `SafeAreaProvider`, `AuthProvider`, `ProfileProvider` y `ToastProvider`. Cualquier pantalla puede llamar `useToast()` para mostrar feedback global sin montar un toast propio.

### Flujos mockeados mientras no existe el endpoint

Cuando el usuario define que un endpoint **todavía no existe**, no se llama al
gateway: el flujo completo se implementa mockeado y queda listo para el cambio.

1. **Contrato**: se agrega en `@discordia/contracts` el request/response
   provisorio, marcado como tal en su JSDoc.
2. **Repository HTTP**: se escribe `HttpXRepository` con sus tests. Queda listo
   pero **no se compone** en la ruta.
3. **Repository mock**: `MockXRepository` satisface la misma interfaz que el
   HTTP y resuelve en memoria.
4. **Composition root**: la ruta (`src/app/*.tsx`) compone el mock y lleva un
   `TODO:` que diga qué repository entra cuando el endpoint exista.
5. **UI**: pantalla, formulario, validación y tests iguales a los demás flujos;
   el botón de acceso queda visible.
6. **Lectura**: si la pantalla muestra datos que el back todavía no expone, se
   mezclan desde el mock con su `TODO:` de reemplazo por el GET.

Cuando el backend publique el endpoint, el cambio se acota al composition root
y a los contratos: se swapea el repository mock por el HTTP y se reemplaza la
lectura local por el GET real.

## Límites del código compartido

Los paquetes y `apps/client/src/shared/` comparten **lógica estable e independiente de plataforma**:

- **`contracts`**: tipos de los DTOs reales (`LoginRequest`, `LoginResponse`, `CreateUserRequest`, `UserResponse`, `ProblemDetail`), errores de dominio del gateway (`InvalidCredentialsError`, `EmailAlreadyExistsError`, etc.) y reglas de formato compartidas (`isValidEmail`, límites de usuario y contraseña).
- **`config`**: lectura de variables de entorno `EXPO_PUBLIC_*` y helpers de entorno.
- **`api-client`**: `ApiClient` genérico que adjunta `Authorization: Bearer`, y ante un `401` refresca una única vez (una promesa compartida), rota tokens y reintenta.
- **`auth`**: `AuthProvider` + `useAuth`, sesión en memoria y `tokenStorage` resuelto por plataforma.
- **`design-system`**: tokens (color, tipografía, espaciado, radios) y componentes React Native compatibles con web, incluyendo componentes de usuario (`UserIdentityButton`, `ReadOnlyField`, `UserFooter`, `InlineEditField`, `CustomStatus`), overlays (`FormModal`, `ModalBackdrop`, `Popover`, `CloseButton`), marca (`Brand`, `DiscordiaMascot`), layout (`AuthScreenLayout`) y hooks (`useInlineEditFocus`).
- **`shared/`** (en `apps/client/src/`): utilidades y componentes compartidos entre features que no pertenecen a un paquete pero son transversales a la app:
  - `components/`: `ChannelIcon`, `FadeModal`, `BackButton`, `PanelHeader`, `DmAvatarPreview`, `AttachmentList`, `ColorPicker` (paleta visual compartida)
  - `profile/`: `ProfileProvider`, que entrega `CompactProfile` y perfil completo a las vistas de la cuenta autenticada
  - `cache/`: almacenamiento de perfil propio, resúmenes públicos con TN, pertenencia a servidores e historial de canales, validado al leerlo
  - `format/`: `formatMemberSince`
  - `hooks/`: `useSubmitError`, `useHomeLayout`, `useAudioControls`, `useDirectMessages`, `useAttachmentPicker`, `useUiSound` y `useUiSoundLoop` (sonidos de interfaz con `expo-audio`, ver "Sonidos de interfaz"), `useSignInSound` (suena solo al iniciar sesión, no al abrir la app con sesión guardada)
  - `layout/`: `useIsCompactLayout`
  - `activity/`: `subscribeToUserActivity`
  - `utils/`: `memberState`
  - `validation/`: `passwordStrength`

No se mueve a `core`/paquete algo solo porque se usa dos veces. Se comparte lo que es transversal y estable.

**Tampoco se duplica.** Antes de crear un hook, componente o helper en
`shared/` o en una feature, se busca con grep por nombre **y** por
funcionalidad en `packages/design-system/src` y en `apps/client/src/shared/`;
si la pieza ya existe, se importa desde donde vive. Dos copias idénticas en
capas distintas son un bug asegurado: una se actualiza y la otra queda vieja
(caso real: `useInlineEditFocus` existía en `design-system/components/hooks/`
y en `shared/hooks/`, con la copia de `shared/` sin importar en ningún lado;
se eliminó). Al agregar o quitar piezas de `shared/`, actualizar el árbol y la
lista de este documento.

## Código sin uso

Una pieza está **muerta** cuando ningún archivo la importa más allá de sus
propios tests: un archivo sin importadores o un export de `design-system` que
nadie importa. Para que no se acumulen componentes huérfanos:

- Al dejar de usar o reemplazar una pieza, se **borra en el mismo cambio**,
  junto con su entrada en `docs/design-system-components.md`. No se conserva
  "por si acaso".
- **Única excepción**: los repositories HTTP de endpoints que todavía no
  existen (`HttpCreateCategoryRepository`, `HttpUserProfileRepository`) pueden
  quedar escritos y sin componer, pero **deben llevar un `TODO`** que diga
  dónde componerlos cuando el endpoint salga. Sin `TODO` es código muerto y
  se borra.
- Al agregar una pieza, confirmar que tiene un consumidor real (una ruta, una
  vista o un `import` de otro módulo), no solo sus tests.

Verificación: buscar el nombre del archivo en `apps/` y `packages/`
(`grep -rn "<nombre>" apps packages`) y confirmar que hay un consumidor. Para
`design-system`, comprobar que cada export de
`packages/design-system/src/index.ts` aparece en algún `import`.

## Autenticación

Flujo completo:

1. `signIn(identifier, password)` → `POST /api/v1/auth/login` con `{identifier, password}`, o `signInWithGoogle(idToken)` → `POST /api/v1/auth/google` con `{idToken}` (ver "Login con Google").
2. El `accessToken` se mantiene en memoria; el `refreshToken` se persiste en SecureStore (native) o en una cookie `HttpOnly` que JS no puede leer (web, ver `docs/platform-resolution.md`).
3. Ante un `401`, `ApiClient` refresca con `POST /api/v1/auth/refresh` (como máximo una vez, con una única promesa compartida para evitar refreshes concurrentes), rota tokens y reintenta la petición original una sola vez.
4. **Diferenciación de errores en refresh**:
   - **Errores de autenticación (400, 401, 403)**: refresh token inválido, vencido o revocado. Se limpia la sesión y se notifica vía `onUnauthorized` / `InvalidRefreshTokenError`.
   - **Errores transitorios (red, timeout, 5xx, 429)**: NO se limpia la sesión. Se lanza `TransientRefreshError` para que la UI pueda informar y permitir reintentar.
5. `signOut` intenta `POST /api/v1/auth/logout` hasta tres segundos, limpia el almacenamiento local y devuelve el estado a `unauthenticated` aun si el gateway falla; Home redirige a `/login`.
6. Al montar, `AuthProvider` intenta restaurar la sesión con un refresh silencioso si existe `refreshToken`. En web omite ese intento tras un logout local. Si el refresh falla por error transitorio, el estado pasa a `unauthenticated` pero los tokens se conservan para reintento manual.

Ver `docs/environments.md` y `docs/platform-resolution.md` para detalles de configuración y almacenamiento por plataforma.

### Login con Google

El cliente obtiene un `id_token` de Google con `expo-auth-session` y se lo pasa al gateway, que lo valida y devuelve un `LoginResponse` como el login normal.

| Pieza | Rol |
| ----- | --- |
| `features/login/data/useGoogleIdToken.ts` | Pide el `id_token` a Google. Si no hay client ID para la plataforma actual devuelve un provider con `isAvailable: false` y el botón no se muestra. |
| `features/login/data/googleClientId.{web,android,ios}.ts` | Elige el client ID de la plataforma (`EXPO_PUBLIC_GOOGLE_*_CLIENT_ID`). |
| `features/login/data/HttpGoogleLoginRepository.ts` | Llama a `AuthProvider.signInWithGoogle` y mapea errores de dominio. |
| `features/login/viewmodel/useGoogleLoginViewModel.ts` | Estado del botón y mensaje de error. |
| `features/login/view/GoogleLoginSection.tsx` | Botón "Continuar con Google"; los errores se muestran con `useToast` (`FeedbackToast`), igual que el login con email. |
| `src/app/+native-intent.tsx` | En native ignora el deep link `com.discordiamobile:/oauthredirect` para que Expo Router no intente navegar a una ruta inexistente. |

Diferencias por plataforma:

- **Web**: Google devuelve el `id_token` directo en un popup que vuelve a la raíz del sitio. `WebBrowser.maybeCompleteAuthSession()` le pasa el resultado a la ventana original y cierra el popup. Se llama en `src/app/_layout.tsx` y no en la ruta de login porque en producción las rutas se cargan al renderizarse: si no, el popup queda abierto mostrando la app y el login se traba en "Conectando con Google…".
- **Android/iOS**: Google devuelve un `code` (PKCE). El canje automático de `expo-auth-session` no expone el `id_token` en el resultado de `promptAsync`, así que se desactiva (`shouldAutoExchangeCode: false`) y el hook canjea el `code` con `exchangeCodeAsync`. El redirect usa el scheme `com.discordiamobile`, declarado en `apps/client/app.json`.
- **No funciona en Expo Go**: el redirect necesita el scheme propio de la app. Para probarlo en el teléfono hace falta una development build o la APK (ver `docs/environments.md`).

Errores (se muestran como toast):

| Situación | Error de dominio | Mensaje |
| --------- | ---------------- | ------- |
| El gateway responde `502/503/504`, o el popup de Google devuelve error | `GoogleLoginUnavailableError` | "No pudimos conectarnos con Google. Probá ingresar con tu email y contraseña." |
| El gateway rechaza el token (`400/401`) | `GoogleLoginRejectedError` | "No pudimos validar tu cuenta de Google." |
| Cualquier otro error (p. ej. de red) | — | "No se pudo iniciar sesión con Google. Intentá nuevamente." |
| El usuario cierra el popup sin elegir cuenta | — | Sin mensaje: se toma como cancelación. |

Para probar los errores en web sin tocar código, bloqueá las URLs que contengan `auth/google` desde DevTools (Red → bloqueo de solicitudes).

Configuración en Google Cloud Console (un client ID OAuth por plataforma):

- **Web**: agregar el dominio del proyecto de Vercel (y el dominio personalizado, si tiene) y `http://localhost:8081` en "Orígenes autorizados de JavaScript" y en "URIs de redirección autorizados".
- **Android**: package `com.discordiamobile` y el SHA-1 del certificado con el que se firma la build (el de EAS para la APK).
- **iOS**: bundle identifier de la app.

## Contratos del gateway

El cliente habla exclusivamente con el API Gateway (`EXPO_PUBLIC_API_URL`), nunca con microservicios directamente.

Todas las rutas viven en `packages/api-client/src/endpoints.ts` (`Endpoints` y `BASE`), que es la única fuente de rutas: el código no arma paths a mano, y si el backend cambia una ruta se toca solo ese archivo. El gateway expone todo bajo `/api/v1/{auth|users|servers}`; las tablas usan la ruta completa para que cada contrato pueda contrastarse directamente con el gateway.

La única ruta fuera de `endpoints.ts` es el rewrite de `vercel.json` (`/api/v1/auth/*`, ver `docs/platform-resolution.md`); si cambia el prefijo de auth hay que actualizar los dos lugares.

### Consumidos hoy

| Endpoint | Body | Respuesta | Compuesto en |
| -------- | ---- | --------- | ------------ |
| `POST /api/v1/auth/login` | `{identifier, password}` | `LoginResponse` | `AuthProvider.signIn` → `HttpLoginRepository` |
| `POST /api/v1/auth/google` | `{idToken}` | `LoginResponse` | `AuthProvider.signInWithGoogle` → `HttpGoogleLoginRepository` |
| `POST /api/v1/auth/refresh` | `{refreshToken}` (en web, vacío: va en la cookie) | `LoginResponse` | `ApiClient` (ante un `401`) y `AuthProvider` al montar |
| `POST /api/v1/auth/logout` | `{refreshToken}` (en web, vacío: va en la cookie) | `204` | `AuthProvider.signOut` |
| `POST /api/v1/users/password-recovery-requests` | `{email}` | `202` | `AuthProvider.forgotPassword` → `HttpForgotPasswordRepository` |
| `POST /api/v1/users/password-resets` | `{token, newPassword}` | `204` | `AuthProvider.recoverPassword` → `HttpRecoverPasswordRepository` |
| `POST /api/v1/users/` | `{email, username, password}` | `201 UserResponse` | `AuthProvider.signUp` |
| `GET /api/v1/users/profiles/{username}` | — | `UserProfileResponse` | `HttpUserProfileRepository.getUserProfile`, `HttpServerRepository.listServerMembers` (un pedido por miembro) y `resolveUsernameFromAccessToken` (con el `sub` del token) |
| `PATCH /api/v1/users/profiles/{username}` | `{alias?, description?, state?, statusText?, avatarCrop?}` | `UserProfileResponse` | `HttpUserProfileRepository.updateUserProfile` |
| `GET /api/v1/users/profiles/{username}/avatar` | — | URL GET firmada, `fallbackColor` y `crop` | `HttpUserProfileRepository` y `HttpServerRepository` |
| `POST /api/v1/users/profiles/{username}/avatar` | `{contentType, crop?}` | URL PUT firmada, vencimiento y headers | `HttpUserProfileRepository.uploadAvatar` |
| `GET /api/v1/users/profiles/{username}/avatar/attempts/{uploadId}` | — | Estado del intento del propietario, motivo y plazos | `HttpUserProfileRepository` |
| `PATCH /api/v1/users/profiles/{username}/avatar` | `{fallbackColor}` | `204` | `HttpUserProfileRepository.updateAvatarColor` |
| `DELETE /api/v1/users/profiles/{username}/avatar` | — | `204` | `HttpUserProfileRepository.deleteAvatar` |
| `GET /api/v1/servers/` | — | `ServerResponse[]` (los del usuario autenticado) | `HttpServerRepository.listServers` |
| `POST /api/v1/servers/` | `{name, description}` | — | `HttpCreateServerRepository` |
| `GET /api/v1/servers/{id}` | — | `ServerDetailResponse` (`ServerResponse` + `myPermissions`: permisos efectivos del usuario para mostrar u ocultar secciones de configuración; vacío para no miembros, solo `administrator` para el propietario) | `HttpServerRepository.getServerDetail` |
| `PATCH /api/v1/servers/{id}` | `UpdateServerInput` | `ServerResponse` | `HttpServerRepository.updateServer` |
| `DELETE /api/v1/servers/{id}` | — | `204` | `HttpServerRepository.deleteServer` |
| `GET /api/v1/servers/{id}/channels/grouped` | — | `ServerChannelsResponse` (solo los canales que el usuario puede ver: server-service filtra por `view_channels`; un no miembro no ve ninguno, aunque las categorías siguen listándose) | `HttpServerRepository.getServerDetail` |
| `GET /api/v1/servers/{id}/members` | — | `ServerMemberResponse[]` | `HttpServerRepository.listServerMembers`, `HttpRoleRepository.listMembers` |
| `GET /api/v1/servers/{id}/members?roleId={roleId}` | — | `ServerMemberResponse[]` (los que tienen ese rol) | `HttpRoleRepository.listMembers` |
| `GET /api/v1/servers/{id}/roles` | — | `RoleResponse[]` | `HttpRoleRepository.listRoles` (pantalla de roles, ajustes y `useServerViewModel` para agrupar la lista de miembros) |
| `POST /api/v1/servers/{id}/roles` | `CreateRoleRequest` (`{name, color}`) | `201 RoleResponse` | `HttpRoleRepository.createRole` |
| `PATCH /api/v1/servers/{id}/roles/{roleId}` | `UpdateRoleRequest` (los campos presentes) | `RoleResponse` | `HttpRoleRepository.updateRole` |
| `DELETE /api/v1/servers/{id}/roles/{roleId}` | — | `204` | `HttpRoleRepository.deleteRole` |
| `POST /api/v1/servers/{id}/members/{username}/roles/{roleId}` | — | `201 MemberRoleResponse` | `HttpRoleRepository.assignRole` |
| `DELETE /api/v1/servers/{id}/members/{username}/roles/{roleId}` | — | `204` | `HttpRoleRepository.removeRole` |
| `POST /api/v1/servers/channels` | `CreateChannelRequest` | — | `HttpCreateChannelRepository` (incluye `type: TEXT|VOICE`, `categoryId?`) |
| `PATCH /api/v1/servers/channels/{channelId}` | `UpdateChannelRequest` | `ChannelResponse` | `HttpChannelRepository.updateChannel` |
| `DELETE /api/v1/servers/channels/{channelId}` | — | `204` | `HttpChannelRepository.deleteChannel` |
| `PUT /api/v1/servers/channels/{channelId}/category` | `{categoryId, position}` | `ChannelResponse` | `HttpServerRepository.moveChannelToCategory` |
| `PATCH /api/v1/servers/channels/{channelId}/roles/{roleId}/permissions` | `{permissions}` | `ChannelRolePermissionsOverrideResponse` | `HttpChannelRepository.overrideChannelRolePermissions` |
| `GET /api/v1/servers/channels/{channelId}/roles/{roleId}/permissions` | — | `ChannelRolePermissionsOverrideResponse` | `HttpChannelRepository.getChannelRolePermissions` (estado inicial de la solapa de permisos) |
| `POST /api/v1/servers/categories` | `CreateCategoryRequest` | — | `HttpCreateCategoryRepository` |
| `PATCH /api/v1/servers/categories/{categoryId}` | `{name?, position?}` | `CategoryResponse` | `HttpServerRepository.updateCategory`, `reorderCategory` |
| `DELETE /api/v1/servers/categories/{categoryId}` | — | `204` | `HttpServerRepository.deleteCategory` |
| `DELETE /api/v1/servers/{id}/members/{username}` | — | `204` | `HttpServerRepository.kickMember` |
| `GET /api/v1/servers/{id}/bans` | — | `ServerBanResponse[]` | `HttpServerRepository.listBans` |
| `POST /api/v1/servers/{id}/bans` | `{username}` | — | `HttpServerRepository.banMember` |
| `DELETE /api/v1/servers/{id}/bans/{username}` | — | `204` | `HttpServerRepository.unbanMember` |
| `POST /api/v1/servers/{id}/invitations` | `{maxAgeSeconds?, maxUses?}` | `201 ServerInvitationResponse` | `HttpServerInvitationRepository` (ruta `invite-server`) |
| `GET /api/v1/servers/{id}/invitations` | — | `ActiveServerInvitationResponse[]` | `HttpServerInvitationRepository` (ruta `invite-server`) |
| `DELETE /api/v1/servers/{id}/invitations/{invitationId}` | — | `204` | `HttpServerInvitationRepository` (ruta `invite-server`) |
| `POST /api/v1/servers/invitations/{token}/join` | — | `ServerMemberResponse` | `HttpJoinServerRepository` (ruta `invite/[token]`) |
| `GET /api/v1/channels/{channelId}/messages` | `?before=&after=&limit=` | `{items, nextBefore, nextAfter}` | `HttpMessageRepository.listMessages` (historial del canal) |
| `GET /api/v1/points/packages` | — | `{items: PointPackageResponse[]}` (precio en centavos, lo define el backend) | `HttpPointsRepository.listPackages` (ruta `points`) |
| `GET /api/v1/points/balance` | — | `{balance}` | `HttpPointsRepository.getBalance` |
| `GET /api/v1/points/history` | — | `{items: PointsLedgerEntryResponse[]}` (más recientes primero) | `HttpPointsRepository.listHistory` |
| `POST /api/v1/points/purchases` | `{packageId}` + header `Idempotency-Key` | `201/200 PurchaseResponse` con `checkoutUrl` de Mercado Pago | `HttpPointsRepository.createPurchase` |
| `GET /api/v1/points/purchases/{id}` | — | `PurchaseResponse` (`pending`, `approved` o `rejected`) | `HttpPointsRepository.getPurchase` (espera de la confirmación) |
| `WS /api/v1/ws?access_token=` | frames `subscribe/unsubscribe/message.send/message.edit/message.delete/dm.send/dm.edit/dm.delete/watch.refresh/ping` | `ready/subscribed/message.created/message.updated/message.deleted/channel.activity/ack/resync_required/error` (`message.deleted` de MD trae `conversationId`) | `MessagingSocket` (eventos en vivo y delta de reconexión por `afterSeq`) |

### Pendientes o todavía locales

| Endpoint | Situación |
| -------- | --------- |
| Orden de categorías y canales | Se persiste en server-service con `PATCH /categories/{categoryId}` y `PUT /channels/{channelId}/category`. El sidebar usa índices 0-based: `Sin categoría` permanece en el índice `0`, las categorías creadas empiezan en `1` y cada canal tiene un índice relativo a su categoría. En native la reorganización se hace manteniendo apretado ~400 ms (`DragDropSurface.native` + `ChannelDragProvider`) con auto-scroll en los bordes y preview flotante. |
| Canales de voz | Seleccionar un canal abre directamente su sala local y muestra una lista de participantes (por ahora, solo el usuario actual) con controles locales de micrófono/auriculares. **TODO:** conectar la sesión a una integración de voz y recibir la lista de participantes del canal cuando exista backend/media transport; todavía no transmite audio ni muestra participantes remotos. |
| Editar/eliminar mensajes de canal y mensajes directos | La edición y eliminación de mensajes de canal van por WebSocket (`message.edit`/`message.delete`, con autor o `manage_messages`) y se confirman en un modal. En MD, `dm.edit`/`dm.delete` solo los permite el autor y el cambio se difunde a ambos participantes con `message.updated` o `message.deleted` (este último con `conversationId`); el borrado también pide confirmación. Los MD usan REST (`/api/v1/conversations`) para listado/historial/no leídos y el WebSocket (`dm.send` + `message.created` con `conversationId`) para enviar y recibir; el historial se pagina con `before` y, al reconectar el socket, se refrescan el listado y la conversación abierta por REST para recuperar lo perdido. Los avisos de lectura y el refresco del listado se agrupan con debounce para no saturar el gateway cuando llega una ráfaga. `HttpDirectMessageRepository` rechaza el envío a uno mismo con un mensaje propio y la acción de enviar mensaje no se muestra en el perfil propio. `MockMessageRepository` queda solo como fallback de `listDirectMessages` cuando no se compone `HttpDirectMessageRepository`. No hay lista de amigos: el `FriendsPanel` se arma con las conversaciones. |
| Username en login por email o Google | `LoginResponse` no devuelve username. El gateway pone el username en el `sub` del access token: el cliente lo usa como clave de búsqueda autenticada en `GET /api/v1/users/profiles/{sub}` y persiste el `username` devuelto por el gateway. (La lista `GET /api/v1/users/users?ids=...` espera UUIDs y responde `403` con el `sub`.) |
| Batch de perfiles de los miembros | **Pendiente en user-service.** Hoy `HttpServerRepository.listServerMembers` consulta perfil y avatar de cada miembro ajeno por username; usa el perfil propio ya cargado para el miembro actual. **Se pide a user-service un `GET /users/profiles?ids=...`** para resolver miembros en una sola petición. |
| Foto y estado personalizado del perfil | `statusText` viene en `GET/PATCH` de perfil; foto y color se consultan por el endpoint de avatar. La carga de imagen va a GCS mediante la URL firmada. |

`LoginResponse = { accessToken, refreshToken?, tokenType, expiresIn, refreshExpiresIn }`. En web `refreshToken` no viene en el body: llega en la cookie `__session`.

Errores: `4xx/5xx` del gateway devuelven `{error}` o `ProblemDetail` (`{type, title, status, detail, instance, timestamp}`). El mapeo a errores de dominio vive en `contracts` y en los repositories de cada feature.

El `detail` del backend nunca se muestra al usuario (es inglés y técnico); el cliente traduce por `status`. La tabla canónica excepción → estado → mensaje en español está en [`errores-del-gateway.md`](errores-del-gateway.md), con el piso común en `describeHttpStatus` (`packages/contracts/src/httpErrors.ts`).

Los perfiles, propios y de otros miembros, se leen con
`GET /api/v1/users/profiles/{username}`; el propio se edita con `PATCH` sobre la
misma ruta. El batch de perfiles de los miembros del servidor está pendiente
(ver "Batch de perfiles de los miembros"). El login acepta email o username. Si
se inicia sesión con email o Google, el username se resuelve con
`GET /api/v1/users/profiles/{sub}`, usando el `sub` del JWT solo como clave de
búsqueda; el username se toma de la respuesta del gateway. Alias, descripción,
estado y texto de estado (máximo 64 caracteres) se sincronizan en el mismo
PATCH; el alias está limitado a 22 caracteres y la descripción a 2000 por el
contrato del backend. La foto y el color se leen desde `GET /avatar`. El cliente revisa la firma,
la estructura y las dimensiones de los bytes de la imagen antes de abrir el
recorte y reservar la carga. Después envía el original a GCS con `PUT` firmado.
Al terminar el PUT, la cuenta activa ve el original local en el perfil y sus
proyecciones. El frontend conserva el ID del intento y el último ID confirmado.
Mientras US mantenga el intento pendiente, el cliente consulta su estado cada
tres horas en primer plano. Un aviso propio del mismo ID adelanta la consulta.
En caso de rechazo se recupera el avatar vigente desde US. Tras la aprobación
el cliente puede sustituir el original por la miniatura oficial en las vistas
compactas. El estado se modela **1:1 con
`UserProfileState`**: no hay `offline`, «No molestar» es el state
`do-not-disturb` y «Invisible» es `hidden` (`HIDDEN` en el backend).
La caché de UI vive en `apps/client/src/shared/cache`: el contrato `Cache`
define `get`, `put` y `remove` por clave. `ProfileCache` coordina cuentas y
aplica un límite de cinco cuentas y un presupuesto conjunto de 50 MB para
metadatos y originales, con desalojo LRU. Cada cuenta tiene un
`UserProfileCache` que combina dos implementaciones del contrato:
`ProfileMetadataCache` guarda alias, descripción, disponibilidad, color y recorte circular, y `AvatarCache`
guarda los bytes de la foto. El repositorio recibe la caché de la cuenta
autenticada y expone `getCompactProfile()` sin pasar el username a las vistas. El
almacenamiento es IndexedDB con dos object stores en web (también en un
escritorio basado en web) y archivos separados en el directorio de documentos
en Android/iOS. Las entradas de la caché anterior se migran al abrirla. Tras
validar la sesión, el perfil propio muestra esa copia mientras consulta el
servidor: el ViewModel pide `getCompactProfile()` al repository y luego
`getUserProfile()`; la respuesta remota reemplaza el fallback en pantalla y
actualiza las dos cachés. `ProfileProvider` comparte dos recursos (`compactProfile`
y `fullProfile`) con sus estados de carga; el esquema de Zod del adaptador valida
los datos persistidos antes de entregarlos como `CompactProfile`. Sin copia
muestra un indicador de carga. Cerrar sesión no borra la
caché. Al superar alguno de los límites, `ProfileCache` elimina juntos los
metadatos y el original de las cuentas menos usadas. `AuthProvider` conserva en exclusiva los tokens y la
validación de autenticación: la caché no acredita una sesión. La descarga de
bytes desde una URL firmada en web necesita CORS del bucket.
Mientras el servidor no responde, el modal propio muestra alias, descripción, foto o color
de fallback y el indicador circular de disponibilidad de la copia local, junto
con un mensaje de carga. Los campos editables requieren el perfil remoto;
el contenido cambia dentro de la misma tarjeta cuando llega. Si falla la consulta,
la copia local permanece visible y se ofrece reintentar.
Si responde el perfil pero falla transitoriamente el endpoint de avatar, el repository
entrega los datos nuevos con la imagen cacheada, si existe. Si no existe, usa el
color de fallback disponible. Un 404/410 elimina la imagen cacheada.
En `features/profile`, `UserProfileModal` coordina el formulario, el resumen de
carga y la vista ampliada de la foto desde `view/components/`. Su borrador de
edición vive en `viewmodel/useProfileModalController`; elegir un color en el
diálogo requiere confirmación y solo se persiste al pulsar Guardar en el
perfil. Eliminar la foto también queda pendiente hasta Guardar, y cerrar el
modal revierte ambos borradores. Los estilos del modal viven en
`view/UserProfileModal.styles.ts`.
La disponibilidad pasa automáticamente de «En línea» a «Ausente» tras cinco
minutos sin actividad, y vuelve a «En línea» cuando se detecta actividad si el
cambio a ausente fue automático. Un estado ausente elegido manualmente se
conserva; esta lógica también es local y no se sincroniza al servidor.
Las burbujas de perfiles públicos muestran la disponibilidad actual cuando no
hay texto personalizado; en el perfil propio, la burbuja vacía conserva el
placeholder «¿Qué estás haciendo?». La edición es inline y la vista de perfil
completo de otras personas se abre desde el panel de perfil de un mensaje
directo.

El recorte conserva la imagen original: la UI representa un círculo con centros enteros
en escala 0..10000 y radio relativo a la mitad del lado menor. La selección de una
foto nueva empieza centrada y con el mayor círculo posible. Desde la foto del
perfil se abre la vista ampliada y **Editar recorte**; aplicar modifica el borrador
y **Guardar** lo persiste. El botón **Recortar** confirma el borrador; la apertura
es inmediata, sin fundido. Mientras el editor está abierto, la tarjeta del perfil
permanece montada pero oculta, conservando su borrador y el fondo con blur;
vuelve a mostrarse al cancelar o confirmar el recorte. El selector de color
se despliega dentro de la tarjeta de perfil, sin otro modal ni desenfoque adicional. El editor muestra la imagen grande y oscurece el exterior
del círculo. Se arrastra manteniendo presionado el mouse o con un dedo; la rueda
o la pinza de dos dedos ajustan el zoom. El cursor cambia de mano abierta a mano
cerrada al arrastrar. También hay controles de acercar, alejar y centrar, y flechas
de teclado en web. No se muestran coordenadas ni porcentajes: el frontend calcula
los enteros del contrato y mantiene el círculo dentro de la imagen. Una nueva carga envía el recorte en el POST; editar el
avatar vigente usa PATCH de perfil con su `uploadId`. Hasta aprobarse la carga,
el perfil compacto sigue mostrando el avatar anterior y su recorte.

El recorte viaja con los metadatos de `CompactProfile` y se guarda en el object
store `sessions` de IndexedDB; los bytes originales van en `avatars`. No se necesita
cambiar la versión de IndexedDB para este campo opcional. Una entrada antigua sin
recorte sigue siendo válida. Si una descarga falla transitoriamente, se muestra la foto cacheada con su propio
recorte. Si no hay foto local, se usa el color del servidor; si no se obtuvo, el
color cacheado, y finalmente el default. No se aplica el recorte de otra foto.
Un 404/410 del objeto o del endpoint de avatar, o una respuesta válida sin avatar,
elimina la foto cacheada y guarda el recorte como ausente. La desconexión, timeout,
401/403, 429, errores del servidor y bytes inesperados conservan intactos los
metadatos, foto y recorte de la caché: no demuestran que la imagen haya desaparecido. Cerrar sesión permanece disponible en
el pie del modal incluso si fallan tanto la consulta del perfil como la caché;
sin datos, el botón **Perfil** del pie de Home permite abrir ese modal.

## Invitaciones a servidores

Cualquier miembro abre **Invitar personas** desde el menú del servidor (`ChannelSidebar`), que navega al modal `invite-server` (feature `inviteServer`).

- Al abrirse genera un enlace con los valores por defecto del backend: vence a los 7 días y no tiene límite de usos. Elegir otro vencimiento o límite no regenera solo, porque cada enlace es una invitación nueva: se pide con **Generar nuevo enlace**.
- El backend devuelve el token una sola vez (guarda solo su hash), así que el enlace no se puede volver a consultar.
- El enlace se arma en `inviteServer/data/inviteLink`: en web con el origen actual (`/invite/<token>`); en native con `EXPO_PUBLIC_WEB_URL` o, si falta, con el deep link `discordia://invite/<token>`.
- **Copiar** usa `expo-clipboard`, que funciona en web, Android e iOS.
- El modal solo crea y copia: el listado de invitaciones activas (sin exponer sus tokens) y su revocación viven en **Ajustes del servidor → Invitaciones** (`InvitesContent`). Su botón compacto **Crear invitación** abre este mismo modal, y la lista se recarga cuando la pantalla recupera el foco (`useIsFocused`), así lo creado allí aparece al cerrarlo.

El enlace abre `invite/[token]` (feature `joinServer`), una ruta **sin guard** para que funcione aunque no haya sesión. Sin sesión ofrece iniciar sesión con `/login?next=/invite/<token>`; `login.tsx` solo acepta `next` de la forma `/invite/<token>` para no abrir un redirect arbitrario. Al aceptar, se une con `POST /servers/invitations/{token}/join` y abre el servidor en `/home`. En Vercel, `vercel.json` reescribe `/invite/:token` al HTML exportado de `invite/[token]`.

En Android, el mismo enlace `https://…/invite/<token>` abre la app si está instalada (Android App Links). Si no está instalada, abre la web. Hacen falta dos piezas:

- **`intentFilters` en `app.json`**: declaran que la app maneja `https://discordorbs.vercel.app/invite*` y `https://project-105149da-9500-4701-9af.web.app/invite*` (Firebase, camino de vuelta atrás), con `autoVerify`. Expo Router recibe el path `/invite/<token>` y abre la misma ruta que en web.
- **`apps/client/public/.well-known/assetlinks.json`**: el export web lo copia a `dist/` y Vercel lo publica en `/.well-known/assetlinks.json`. Cada dominio de los `intentFilters` tiene que servir este archivo; si se cambia el dominio web, hay que actualizar los `intentFilters` y `EXPO_PUBLIC_WEB_URL` (`eas.json`) y generar una build nueva. Lista las huellas SHA-256 de los certificados que firman el APK. La primera es la del keystore de EAS (proyecto `discordia` en expo.dev → Credentials → `com.discordiamobile`). La segunda es la del keystore de debug que genera `expo prebuild`, usado por las builds locales (`gradlew assembleRelease`). Si se rota la clave de EAS, hay que actualizar la huella; si no, Android deja de verificar el dominio y el link abre la web.

## Compra de puntos

La ruta `points` (feature `points`) muestra el saldo, los paquetes y el historial, y se abre con **Puntos** desde el perfil propio. Comprar crea la compra en payments-service y abre el checkout de Mercado Pago:

- **Web**: se navega en la misma pestaña (`openCheckout.web.ts`), porque un `window.open` después del POST lo bloquean los navegadores. Mercado Pago vuelve a `/points?external_reference=<id de la compra>` y la ruta le pasa ese id al ViewModel.
- **Android/iOS**: el checkout se abre con `expo-web-browser` (`openCheckout.ts`); al cerrarlo, la pantalla sigue en `points`.
- **Los puntos los acredita el backend** cuando Mercado Pago le notifica el pago por webhook, nunca la vuelta del usuario. Por eso `usePointsViewModel` consulta `GET /points/purchases/{id}` cada 2 s mientras la compra está `pending` (hasta 2 min, después ofrece **Ya pagué, actualizar**) y recién al resolverse avisa el resultado con un toast y recarga saldo e historial.
- La `Idempotency-Key` se genera por paquete y se conserva hasta que el pedido sale bien: reintentar tras un error de red reutiliza la misma compra. El gateway la permite en CORS.

## Layout del home y paneles

El home se adapta a dos modos: escritorio, donde conviven todos los paneles, y compacto/móvil (`isCompact`), donde se ve un panel a la vez.

`HomeScreen` orquesta únicamente la experiencia de inicio (perfil, amigos y mensajes directos). El estado y las acciones del servidor activo —canales, categorías, miembros, mensajes y sus modales— se concentran en `features/server/viewmodel/useServerWorkspaceViewModel`, mientras que `features/server/view/ServerWorkspace` resuelve su presentación de escritorio y compacta. `HomeLayout` conserva la responsabilidad transversal de alternar Inicio/Servidor y coordinar la navegación por swipe, sin implementar las operaciones del servidor.

### Lista de miembros por rol

`MemberSidebar` arma la lista en dos partes, en este orden (`groupMembersByRole` en `features/server/model/ServerModel.ts`): **bandas de rol** (de mayor a menor `position`) y "EN LÍNEA".

- **Bandas de rol**: una banda por rol, ordenadas de menor a mayor `position`, con el encabezado en el color del rol (`ROL — n`). Cada miembro aparece bajo su rol de mayor `position`; quien tiene varios roles queda solo bajo el de mayor jerarquía. `@everyone` no abre banda propia.
- **"EN LÍNEA"**: reúne a los miembros **sin rol propio** (o sea, únicamente `@everyone`), con cualquier estado. Conectados que sí tienen rol no aparecen ahí: van en la banda de su rol (arriba, en las bandas anteriores).
- No hay sección de desconectados: `StateStatus` son los cuatro estados de user-service (`ONLINE`, `IDLE`, `DO_NOT_DISTURB`, `HIDDEN`) y `offline` no existe.
- Los roles llegan en dos pedidos: el nombre de los que tiene cada miembro viene en `GET /servers/{id}/members` (`ServerMemberResponse.roles`) y la jerarquía y el color, en `GET /servers/{id}/roles`. `useServerViewModel` pide ambos y el home los recibe por el `RoleRepository` que compone `src/app/home.tsx` (igual que la pantalla de roles y los ajustes). Si el pedido de roles falla, la lista sigue con las bandas de rol vacías pero los de "EN LÍNEA" siguen apareciendo.
- La búsqueda filtra dentro de cada parte y descarta las bandas que quedan sin miembros, para no dejar un encabezado de rol colgado.

### Pantalla de roles

La ruta `roles` (`src/app/roles.tsx?serverId=...`) administra los roles de un servidor en pantalla completa (lista a la izquierda + formulario en modal). Es una feature propia (`features/roles`) porque tiene su propio repository: los roles no se mezclan con `ServerRepository`, que responde por el servidor y resuelve los perfiles de sus miembros.

- `RoleRepository.listMembers` devuelve **usernames**, no perfiles: server-service solo expone `username` y `joinedAt` en sus miembros, y resolver alias y avatares sería un pedido por miembro a user-service que esta pantalla no necesita.
- El modal de miembros pide los dos listados juntos (`GET /members` y `GET /members?roleId=`) y deduce el estado del botón de cada miembro por diferencia.
- Solo el propietario del servidor puede administrar roles (server-service responde `403` al resto). El cliente no replica esa regla: muestra la acción siempre y traduce el `403` a un mensaje propio (`RoleAccessDeniedError`).
- `roleId` es `int64` (BIGSERIAL), no un uuidv7 como `channelId` o `categoryId`: en `contracts` es `number` y en las rutas se interpola sin comillas.
- `position` ordena la presentación y todavía no expresa jerarquía de permisos.
- `@everyone` (posición 0) no ofrece gestión de miembros en ninguna de las dos pantallas: en `RolesScreen` la fila no muestra el ícono de miembros y en `RolesContent` se ocultan el botón "Gestionar miembros" y el panel inline. Lo tiene todo miembro apenas entra al servidor, y el backend responde `409` (`EveryoneRoleProtectedException`) si se lo pide igual por API.
- `permissions` (`Role.permissions`) son los códigos vigentes del rol, que llegan en `RoleResponse` y se guardan en `POST`/`PATCH`: el campo reemplaza al conjunto completo, así que un arreglo vacío le quita todos los permisos. El `PATCH` se arma con los campos que cambiaron (`toUpdateInput` en `useRoleForm`, y el mismo criterio en `RolesContent.handleUpdate`), porque el backend aplica solo los presentes: así, al editar `@everyone` no se le mandan nombre ni color, que el backend tiene fijos y rechazaría con `409`.

### Ajustes del servidor

La ruta `server-settings` (`src/app/server-settings.tsx?serverId=...`) es el panel de ajustes: un layout dividido con `ServerSettingsSidebar` a la izquierda y, a la derecha, la solapa activa (`EditServerContent`, `RolesContent`, `MembersContent`, `InvitesContent`, `BansContent` o `DeleteServerContent`, todos en `features/server/view/components/`). Se abre desde el popover de acciones del `ChannelSidebar` ("Ajustes del servidor") y reemplazó a los modales `EditServerModal` y `DeleteServerModal` del home: hoy el popover ya no ofrece editar/eliminar directo, y esos modales se borraron porque no quedaron consumidores (el tipo `EditServerInput` vive en `model/EditServerForm.ts`).

- Las secciones se filtran con los permisos efectivos del detalle (`ServerDetail.myPermissions`, que calcula server-service): `allowedServerSettingsTabs` (`ServerModel.ts`) muestra editar/eliminar solo al propietario (el backend compara `ownerUsername`, no un permiso), roles con `manage_roles` y baneos con `ban_members`, y deja Miembros e Invitaciones para cualquier miembro. Tanto la lista de `ServerSettingsSidebar` (`visibleTabs`) como el contenido usan `currentTab`, que cae en la primera solapa permitida cuando la pedida por URL (`tab=delete`) quedó oculta. El gating es cosmético: la autorización sigue siendo el 403 del backend.

- Los campos de texto usan `TextField`/`FormControllerTextInput` del design system, igual que el resto de los formularios de la app (antes cada panel reimplementaba inputs a mano con `TextInput` crudo).
- `RolesContent` administra roles dentro de los ajustes sobre el mismo `RoleRepository` de `features/roles`: lista con drag & drop (item `role` de `ChannelLayoutDragItem`) + panel de edición con nombre, color y permisos (los permisos se persisten en el backend; el panel dejó de ser solo local). El botón y el panel de miembros no aparecen para `@everyone`. En mobile la cabecera desacopla su contenedor del padding horizontal de la lista para alinear el botón de volver con las demás solapas. En el panel de permisos, las opciones se agrupan en General, Canales y categorías (gestionar canales y categorías), Miembros, Roles y Avanzado.
- El panel de miembros de `RolesContent` lista con perfil completo (avatar, alias y `@username`), resueltos por `ServerRepository.listServerMembers` en vez de usernames sueltos; cada fila lleva un `Switch` que asigna o quita el rol de forma optimista (revierte si server-service rechaza). El botón "Gestionar miembros (N)" abre/cierra el listado, que se busca por nombre o username y se ordena alfabéticamente. El conteo por rol se deriva de esa misma lista (un solo `GET /members`), reemplazando un pedido por rol.
- El borrado de un rol se confirma en línea en la barra de acciones del formulario: `Alert.alert` es un no-op en react-native-web, así que con un `Alert` el tacho no borraba nada en web (mismo criterio que la confirmación inline de `ProfileActions`).
- `MembersContent` muestra los roles de cada miembro (`ServerMember.roles`, los nombres que devuelve `GET /servers/{id}/members`) y su lista viene de ese mismo endpoint. En pantallas compactas/móviles la lista se adapta a tarjetas flexibles que evitan desbordes horizontales, omitiendo las cabeceras fijas de tabla de escritorio.
- La moderación de miembros vive en `MembersContent`: el popover de cada fila ofrece **Banear** y **Expulsar** (nunca en la fila de la cuenta actual, `currentUsername`) y ambos abren `MemberModerationModal`, que explica la consecuencia antes de enviar (`DELETE /servers/{id}/members/{username}` y `POST /servers/{id}/bans`, vía `useMemberModerationViewModel` en `ServerRepository`). El modal usa `FadeModal` y no `FormModal`: el panel es una columna y el `absoluteFill` de `FormModal` oscurecería solo esa columna.
- El silencio temporal (`mute_members`) vive en el mismo popover: **Silenciar** abre `MuteMemberModal` para elegir una duración (60s, 5m, 10m, 1h, 1d, 1w) y **Quitar silencio** lo levanta al instante. El estado vigente se pide con `GET /servers/{id}/mutes` (`useMuteMemberViewModel`); `ServerPermissionVerifier` revoca `send_messages` mientras el miembro está silenciado y el vencimiento lo resuelve la consulta por `mutedUntil`, así que recupera el envío sin intervención manual. La voz queda pendiente: hoy no hay permiso que la regule.
- Los estados que server-service documenta para kick/ban (403 sin permiso, 404 sobre un no-miembro, 409 sobre el propietario o un ban ya existente) se traducen en `HttpServerRepository` a `MemberModerationError` con mensaje propio; el resto se propaga como `ApiError` y la vista responde con un mensaje genérico.
- La jerarquía también se valida en el cliente: `useMemberModerationViewModel.canModerate` oculta el menú de Banear/Expulsar en filas con rol igual o superior al del moderador (CA2) y sin `kick_members`/`ban_members` (CA3). La posición sale de los roles que tiene asignados el propio usuario (`currentMember`), nunca del catálogo del server: leer el catálogo completo haría que cualquiera heredara el rol más alto. Los permisos, en cambio, llegan del backend en `myPermissions` del detalle y se leen con `grantsPermission`, así que cliente y servidor no calculan dos veces lo mismo. El propietario del servidor queda por encima de cualquier rol y siempre puede. El ViewModel vuelve a validar en `confirm()` por si la UI dejó pasar la acción.
- Server-service es la autoridad de estas reglas: `MemberHierarchyChecker` compara la posición más alta de cada uno y rechaza con `MemberHierarchyViolationException` (403) cuando el objetivo tiene un rol igual o superior, ignorando `@everyone` y las asignaciones dadas de baja. El chequeo va **después** de confirmar la membresía, para que un no-miembro siga respondiendo 404 y no 403. La UI es la primera barrera, pero el backend la aplica igual.
- Sobre roles, server-service agrega restricciones propias, todas con `type` en el `ProblemDetail` porque comparten estado con otros rechazos: `RoleHierarchyViolationException` (403) impide mover un rol por encima del propio, `AdministratorSelfRevocationException` (409) impide quitarle `administrator` al rol propio, y `DefaultRoleDeletionException` (409) impide borrar el rol que el servidor tiene como rol por defecto.
- `administrator` es asunto del propietario y de los administradores **en las dos direcciones**: `manage_roles` alcanza para todos los permisos salvo para entregar o quitar ese, que exige `requireGrantingAdministrator` (owner o ya tener `administrator`). La revisión de `UpdateRoleService` mira si el conjunto *cambia* el permiso, no si viene presente, para no bloquear una edición que lo conserva. El gate está replicado en la ruta de permisos por canal: `OverrideChannelRolePermissionsService` acepta `administrator` en su catálogo y sin el chequeo sería una puerta de entrada que esquiva el control de la ruta de roles. Hoy las sobrescrituras de canal no se aplican a la autorización (que solo lee permisos a nivel de servidor), pero se cierran preventivamente. Esta última no es una protección permanente: la vía es dejar de configurarlo como tal (en Ajustes, chip `@everyone`, que viaja como `defaultRoleId: 0`) y borrarlo después. El bloqueo existe porque el borrado de rol es lógico, así que la FK de `servers.default_role_id` no lo impide y dejaría la referencia apuntando a un rol dado de baja: los miembros nuevos entrarían sin ese rol y el join lo saltea en silencio.
- `RolesContent.confirmDelete` avisa con un toast cuando el backend rechaza el borrado. Antes devolvía `false` en un catch vacío, así que cualquier rechazo (falta de permiso, rol protegido, rol por defecto) cerraba el modal sin dar feedback.
- Guardar (crear o editar) un rol también avisa con un toast de éxito; antes solo había feedback cuando server-service rechazaba.
- La solapa **Baneos** (`BansContent`) lista los bans vigentes (`GET /servers/{id}/bans`, `useBansViewModel`) y levanta el ban de cada fila (`DELETE /servers/{id}/bans/{username}`): al levantarlo, la fila sale de la lista sin recargar la pantalla. El listado también exige `ban_members` (o ser propietario), igual que banear y levantar: server-service lo verifica en el caso de uso `ListServerBansService`, así que un usuario sin el permiso ve el 403 traducido y no una lista vacía.
- El ícono del servidor vive en `features/serverIcons` y sigue el flujo de la foto de perfil. Solo el propietario lo cambia, desde la solapa Editar (`EditServerContent`). Al elegir una imagen se abre el mismo `AvatarCropEditor` del perfil, y el recorte viaja con la carga. El cambio se aplica al guardar, con `useServerIconSettings`:
  - **Carga nueva:** `POST /servers/{id}/icon/uploads` y `PUT` firmado al bucket. Después se consulta el intento (`waitForServerIconApproval`) hasta que el servicio de imágenes lo aprueba o lo rechaza. Si tarda más de 30 s, sigue esperando en segundo plano y avisa con un toast.
  - **Recorte:** `PATCH /servers/{id}/icon` sobre el ícono vigente.
  - **Quitar:** `DELETE /servers/{id}/icon`.

  La barra de servidores pide los íconos aparte, con `GET /servers/icons` (`useServerIconsInSummaries`), porque la lista de servidores se cachea en disco y las URLs firmadas vencen. Los vuelve a pedir antes del vencimiento y cuando los ajustes avisan un cambio (`notifyServerIconChanged`). Si la carga falla, se ven las iniciales.
- El borrado de categorías desde el `ChannelSidebar` pide confirmación en `ConfirmDeleteModal` (`features/server/view/components/`), tanto en web como en mobile. El modal explica cuántos canales caen y recién después llama a `deleteCategory`. Sigue el criterio de `MemberModerationModal`: `FadeModal` y no `FormModal`, porque el home es una columna y el `absoluteFill` de `FormModal` oscurecería solo el sidebar. Si el borrado falla, el modal queda abierto con el error.

### Ajustes del canal

La ruta `channel-settings` (`src/app/channel-settings.tsx?serverId=...&channelId=...`) compone los repositories y delega la coordinación en `useChannelSettingsViewModel`. `ChannelSettingsScreen` presenta un layout dividido en escritorio y menú/contenido en compacto, con tres solapas: editar nombre/tema, sobrescribir permisos por rol y eliminar el canal.

- Las solapas se filtran con `allowedChannelSettingsTabs` (`ServerModel.ts`) sobre `myPermissions`: editar y eliminar exigen `manage_channels` y la de sobrescrituras `manage_roles` (lo que el backend valida en cada mutación). Con ninguna de las dos, la pantalla muestra "No tenés permisos para editar este canal" en vez de un 403 al guardar. La entrada al engranaje del canal en `ServerWorkspace.openChannelSettings` se oculta con el mismo criterio: sin esos permisos el handler queda `undefined` y el `ChannelSidebar` no renderiza el botón. La entrada a los ajustes del servidor sí queda siempre visible para miembros, porque adentro cada solapa se filtra aparte.

- El canal se resuelve desde el layout agrupado del servidor porque server-service no expone un `GET` individual. Los roles se cargan en paralelo para el selector de permisos; si fallan, la edición del canal sigue disponible.
- La solapa de permisos pide el estado vigente con `GET /servers/channels/{channelId}/roles/{roleId}/permissions`: mientras no haya sobrescritura en ese canal, el backend devuelve los permisos que el rol ya tiene en el servidor, así que la primera edición arranca con esos valores y no en blanco. Cuando hay sobrescritura, manda esa: guardar reemplaza el conjunto completo del rol en ese canal (un arreglo vacío lo deja sin permisos solo acá) y no toca los permisos del rol en el resto del servidor, por lo que el listado de roles del ViewModel no se modifica.
- El selector de rol de esa solapa solo ofrece los roles que el usuario puede administrar: server-service responde 403 cuando el rol queda por encima de su posición más alta (`MemberHierarchyChecker.ensureCanReorderRole`), también en la lectura, porque el `GET` reusa `OverrideChannelRolePermissionsService`. `useChannelSettingsViewModel` carga la fila propia de `GET /servers/{id}/members` y recorta con `highestRolePosition` (`ServerModel.ts`, el mismo cálculo que usa la moderación de miembros), en vez de ofrecer un rol que va a fallar y dejar los switches vacíos. El propietario ve todos. Si la fila propia no se pudo cargar, la lista queda con el rol base, que es el único que cualquiera puede tocar.
- Guardar el nombre o tema actualiza el detalle local del ViewModel, de modo que el sidebar de ajustes refleja el resultado sin otra carga.
- Eliminar exige escribir el nombre exacto y, al completar el `DELETE`, vuelve a `/home`.
- La interacción específica del indicador de scroll vive en `scrollIndicatorInteraction.web.ts`; el módulo base no referencia `window` y native conserva el desplazamiento táctil.

### Acciones de fila del sidebar de canales

- El engranaje de un canal abre `channel-settings`. Editar y eliminar una categoría, el "+" de la categoría y el engranaje del canal se revelan por hover **solo en web no compacta**. En cualquier otro caso quedan siempre visibles: en táctil no hay hover, así que gatearlos por hover los volvería inalcanzables. La regla única está en `rowActionsVisible` (`ChannelSidebar`).
- En compacto los botones de acción bajan a `COMPACT_ACTION_SIZE` (32px) para convivir con el nombre de la fila; cada uno lleva `hitSlop={COMPACT_ACTION_HIT_SLOP}` para que el área táctil siga siendo de `minTouchTarget` (44px).

### Navegación en modo compacto

- `CompactPane` (`shared/hooks/useHomeLayout.ts`): `list` (lista de conversaciones o canales del servidor), `content` (canal activo, `FriendsPanel` o conversación de DM), `members` (miembros del servidor) y `direct-message` (conversación de DM abierta).
- En layout compacto, los gestos horizontales permiten deslizar entre paneles existentes: lista ↔ contenido, contenido ↔ miembros y lista ↔ conversación directa; en Inicio, contenido también alterna Amigos/Actividad. Los cambios por swipe animan la entrada del siguiente panel desde el sentido del gesto (220 ms) y desvanecen el panel saliente (120 ms). Los cambios por controles existentes usan un fade de entrada (160 ms). Se ignoran gestos verticales y se desactivan mientras está abierto el teclado. Escritorio conserva la navegación y presentación actuales, sin transición de panel.
- `activityVisible` es un estado **superpuesto** dentro de `HomeLayout`, no un `CompactPane`: en desktop el `ActivityPanel` se muestra como columna junto a `FriendsPanel`; en mobile ocupa toda la pantalla con `BackButton` para volver.
- El perfil propio (`UserProfileModal`) y el de otros miembros (`PublicProfileModal`) se abren como **modal centrado en todos los modos**: no existe panel lateral de perfil ni un pane `profile`.
- El botón "Amigos" del `DmSidebar` abre `FriendsPanel`, que expone el toggle de actividad (ícono `eye`) en su header.
- `FriendsPanel` no tiene endpoint propio: se arma con las mismas conversaciones que el `DmSidebar` (`listDirectMessages()`), agrupadas en secciones por disponibilidad — EN LÍNEA / OCUPADOS / AUSENTES, con contador — y con un buscador por nombre. Los tabs (`Todos`, `En línea`, `Ocupado`, `Ausente`) filtran por sección; "Ocupado" se resuelve por `availabilityTab()`, que mira el state `do-not-disturb` (no hay bandera aparte) y cuelga `hidden` de EN LÍNEA, así nadie aparece en dos grupos. Al tocar una fila se abre el DM.

### Ancho de los paneles laterales

`DmSidebar`, `DmProfileSidebar`, `ChannelSidebar`, `MemberSidebar` y `ActivityPanel` siguen el mismo patrón de dos estilos:

```ts
column: {width: 240, flexGrow: 0, flexShrink: 0},             // escritorio: ancho fijo
columnCompact: {width: undefined, flexGrow: 1, flexShrink: 1}, // compact: llena lo que resta
```

- El override **debe** anular `width` con `undefined` y crecer con flex para ocupar lo que resta de ventana.
- No usar `width: '100%'` + `maxWidth` en el estilo base "para hacerlo responsive": el override no resetea `maxWidth`, el panel queda topeado y deja un gap contra el borde (le pasó a `ChannelSidebar` y `ActivityPanel`; la solución fue volver al ancho fijo y dejar el responsive al modo compact).
- `ActivityPanel` usa `columnFull: {width: undefined, flex: 1}` (patrón de `DmProfileSidebar`) cuando se abre full-screen en mobile.

### Acciones en modales

- Los botones primarios (p. ej. "Guardar" del perfil) van en un footer fijo **fuera** del `ScrollView`, para que no requieran scroll; si la fila de acciones no entra en el ancho chico, se envuelve con `flexWrap: 'wrap'`.
- Si el contenido de un modal desborda, usar `CustomScroll` (design-system) en vez de `ScrollView`: su indicador aparece solo cuando hay desborde. Eso aplica cuando la tarjeta tiene alto fijo (p. ej. `UserProfileModal`, con `height` + `flex: 1` **dentro** de la tarjeta); si la tarjeta se dimensiona por contenido con `maxHeight`, usar `ScrollView` con `flexShrink: 1` (ver `docs/guia-hooks-y-componentes.md`, sección `Modal`).
- La tarjeta del modal **no** lleva `flex: 1`: en native eso la colapsa cuando su padre es de alto automático. Se dimensiona por contenido y se limita con `maxHeight` en px desde `useWindowDimensions` (`PublicProfileModal` es el caso de referencia).

## Sonidos de interfaz

`useUiSound(nombre)` devuelve una función que reproduce un sonido corto, y
`useUiSoundLoop(nombre, activo)` lo repite mientras `activo` sea verdadero. Los
archivos están en `apps/client/assets/sounds` y son de una misma familia: lo que
prende algo sube de tono y lo que lo apaga baja. Un sonido nuevo tiene que
respetar el mismo formato (MP3 mono, 22 050 Hz, 56 kbps) y durar menos de medio
segundo, salvo los que se repiten, que traen el silencio entre vueltas en el
archivo.

| Sonido | Cuándo suena | Dónde |
|---|---|---|
| `signIn` | Al iniciar sesión, no al abrir la app con sesión guardada | `useSignInSound` |
| `voiceJoin` / `voiceLeave` | Al entrar o salir de una sala, y cuando otra persona entra o sale de la tuya | `useVoiceSession` |
| `mute` / `unmute` | Al silenciar o activar el micrófono | `useAudioControls` |
| `deafen` / `undeafen` | Al ensordecerse o dejar de estarlo | `useAudioControls` |
| `cameraOn` / `cameraOff` | Al prender (cuando arrancó) o apagar la cámara | `useVoiceSession` |
| `screenShareStart` / `screenShareStop` | Al empezar o dejar de compartir pantalla, también desde el aviso del navegador | `useVoiceSession` |
| `message` | DM de otra persona o mención, salvo con esa conversación abierta o en "No molestar"; una ráfaga suena una vez | `useIncomingMessageSound` |
| `callIncoming` | Se repite mientras te llaman por DM | `usePrivateCallsState` |
| `callOutgoing` | Se repite mientras llamás por DM | `usePrivateCallsState` |

Al entrar a una sala no suena una vez por cada persona que ya estaba: hasta
quedar conectado solo se anota quién está.

## Compartir pantalla en Android

Android captura con MediaProjection a la resolución física del panel (p. ej. 1080×2400) y solo
entrega cuadros cuando la pantalla cambia. Con simulcast, cada cambio de capa espera un cuadro
completo, así que con la pantalla quieta los demás la veían en negro. `screenShareSupport.native.ts`
publica una sola capa (1,5 Mbps, 15 fps) y achica la captura para que el lado largo no pase de 1280
px. En web se mantienen los valores de LiveKit.

## Decisiones documentadas

- **No Vite / React Router / React Native CLI**: todo el build y la navegación pasan por Expo y Expo Router.
- **No Redux/Zustand**: `Context` + hooks resuelve el estado de sesión; no se justifica un store global.
- **Acceso token**: en memoria (access) + almacenamiento seguro (refresh). En web el refresh viaja en una cookie `HttpOnly` + `Secure` + `SameSite=Strict` (ver `docs/platform-resolution.md`).
- **iOS requiere macOS/Xcode**: no se puede compilar iOS en Linux; ver `docs/environments.md`.

## Referencias

- Contratos originales: `Codigo/api-gateway-java` y `Codigo/user-service` (solo lectura).
- ADR previos: `docs/adr/ADR-001_MVVM_Y_ORGANIZACION_POR_FEATURES.md` en el repo mobile (histórico).


### Cachés y ventanas de listas

La estrategia, límites, unidades y puntos de configuración están en
[Convenciones de caché](cache-conventions.md).

### Perfiles públicos de miembros

Las superficies minimizadas (lista de miembros, ajustes del servidor, mensajes
directos y amigos) usan un resumen liviano: perfil público más miniatura. El
cliente pide `GET /users/profiles/{username}/avatar/thumbnail` a través del
gateway; la respuesta trae una URL firmada efímera y un `uploadId`. El cliente
descarga los bytes y los guarda en una caché propia de miniaturas
(`publicProfileCache`, 100 MB, IndexedDB en web y directorio de documentos en
native), separada de la caché de 50 MB del perfil propio. Nunca persiste URLs
firmadas: si el `uploadId` cambia, descarta la miniatura anterior. Sin miniatura
servible, la fila usa `fallbackColor` y las iniciales; una lista nunca pide el
avatar completo.

Abrir una tarjeta pública hace una consulta nueva de perfil y avatar completos
mediante `HttpPublicProfileRepository`, conectado desde el layout raíz.
Mientras espera, la tarjeta muestra «Cargando perfil», sin perfil compacto ni
datos anteriores. Un error del perfil permite reintentar; si solo falla el
avatar se conserva el perfil sin foto. Los resúmenes publican primero la copia
local y después la respuesta liviana confirmada por el backend. Cerrar o
cambiar de usuario descarta respuestas tardías y reabrir vuelve a consultar.
Las URLs firmadas no se persisten localmente.

La pertenencia al servidor sigue las [convenciones de caché](cache-conventions.md), separada de
perfiles y TNs, por cuenta autenticada y servidor. Persiste usernames, identificadores,
roles y fecha de ingreso en IndexedDB (web) o documentos (native), con expulsión LRU.
El cargador compartido de la barra lateral y los ajustes muestra primero su ventana;
consulta la pertenencia en segundo plano y la reemplaza por la respuesta autoritativa,
incluidas altas y bajas. Una respuesta 403/404 invalida la copia; un fallo técnico
conserva los miembros visibles. Las bajas, expulsiones y baneos confirmados actualizan
la caché local. Los permisos de una operación siempre se verifican en el backend.

Las listas de miembros devuelven los perfiles cacheados sin esperar consultas de
perfiles; si solo se conoce la pertenencia, reservan la fila con un skeleton.
Un perfil sin copia local que falla muestra el username y un estado de error.
La fila de la cuenta autenticada usa también la caché del perfil propio del
provider, sin esperar al perfil completo ni depender de un resumen público.
Cuando ese dato está disponible se considera lista, conservando sus roles e ID.

El catálogo publica después los resúmenes y las vistas actualizan alias,
presencia, recorte y TN sin cambiar IDs de selección o roles. Filtros y secciones
usan esos mismos datos visibles. Las consultas simultáneas del mismo username
comparten la petición. El catálogo procesa grupos de ocho usuarios, con hasta cuatro
consultas de resumen simultáneas por grupo, y publica cada grupo completo en una sola
actualización reactiva, conservando los valores anteriores mientras espera. Un uploadId sin
cambios reutiliza los bytes locales. Una respuesta anterior no reemplaza la caché
confirmada por una apertura posterior del perfil.

Los autores de mensajes de canal usan el mismo catálogo y la misma caché pública
que los miembros, aunque ya no pertenezcan al servidor. El avatar aparece solo
en la primera fila de una secuencia del mismo autor. Se muestra la TN cacheada
mientras se actualiza; si falta, un skeleton ocupa únicamente el avatar y deja
visible el texto. Sin TN servible se usan iniciales y el color del autor cacheado
o, si no hay perfil disponible, el de la cuenta autenticada. El perfil propio
conserva su avatar ya disponible.

El historial solicita los autores aún no pedidos en la sesión; las consultas
comparten usuarios en vuelo con la lista de miembros, aun si los lotes difieren.
Las actualizaciones explícitas de miembros pueden volver a refrescar perfiles.
La cola del catálogo limita el trabajo remoto a cuatro usuarios a la vez,
incluyendo lotes de distintas superficies, sin hacer esperar la lectura de
perfiles cacheados. Los errores terminan la carga del avatar; no dejan skeletons
indefinidos.

El catálogo en memoria se renueva al cambiar la cuenta y se dispone al salir.
Los presupuestos de 100 MB públicos y 50 MB propios cuentan metadatos y archivos
comprimidos, con desalojo LRU; no son una cota de la RAM total ni del raster de las
imágenes visibles. La persistencia native admite el Blob de React Native mediante
FileReader cuando no existe arrayBuffer; web espera el commit de IndexedDB.


### Infraestructura reactiva de realtime (F1)

`shared/realtime/model/RealtimeEventSource.ts` define una fuente push y
`shared/realtime/data/ReactiveMessagingSocket.ts` la implementa como wrapper del cliente
existente. Su Observable de frames no tiene replay; su estado sí conserva el último valor.
Valida JSON y descarta callbacks de conexiones reemplazadas mediante referencia y generación.
Reutiliza backoff, refresh de sesión y protocolo de MessagingSocket.

El layout autenticado compone una factory para `RealtimeProvider`. El provider crea el
runtime dentro de un efecto; su estado canónico se publica mediante Signals, como los
stores existentes del frontend, sin un uso directo de useSyncExternalStore ni otra copia
React de la sesión. Su cleanup dispone el transporte y los streams. StrictMode
puede crear otra instancia después de ese cleanup sin reutilizar un cliente cerrado.
Logout y cambio de cuenta retiran el provider anterior. El token se lee al conectar,
no se captura una copia en el constructor del runtime.

Home, ajustes de servidor y ajustes de canal consumen `useMessagingSocket()`: devuelve
el mismo cliente que está decorando el wrapper. No hay un socket adicional para eventos
reactivos y las rutas no son propietarias del cierre. Los oyentes de chat se registran
por canal con identidad independiente; el primer interés crea subscribe y el último
retira unsubscribe. Reconectar conserva el mayor cursor del canal. Un callback de una
vista no reemplaza al de otra ni su cleanup retira una suscripción posterior.

Los nonces correlacionan acciones con acks;
no ofrecen una garantía general contra reentregas. La fuente no deduplica dos frames
iguales de la conexión vigente. El [plan recuperable](pending/implementacion-notificaciones-tiempo-real.md)
describe F1 completa, la infraestructura de F2 y las etapas funcionales pendientes.


### Estado de actividad

Hay dos estados distintos:

- **El propio, elegido** (En línea, Ausente, No molestar, Invisible), que se guarda en
  user-service. El ausente automático lo maneja `useUserProfileViewModel`: tras
  `EXPO_PUBLIC_IDLE_TIMEOUT_MS` sin actividad (5 minutos por defecto) hace el mismo `PATCH` que el
  cambio manual, con `stateSource: 'INACTIVITY'`. Con la próxima actividad vuelve a "En línea"
  solo si el ausente era automático. user-service nunca deja que un cambio por inactividad pise una
  elección manual, aunque venga de otro dispositivo, y devuelve el estado vigente. Guardar otros
  datos del perfil no reenvía el estado si no cambió, para no volver manual un ausente automático.
- **El de los demás, en vivo**, que calcula Messaging combinando la conexión con el estado
  elegido. `PresenceDirectory` (uno por sesión realtime) junta el interés de las vistas, consulta
  con `presence.query` en lotes de hasta 100 y vuelve a consultar a un usuario cuando llega su
  `presence-refresh`, y a todos al conectarse o reconectarse. Las vistas lo leen con
  `usePresenceStatuses` y lo combinan con `presentedState`: mientras no hay respuesta muestran el
  estado del perfil, e Invisible se muestra como "Desconectado".

Lo aplican la lista y los ajustes de miembros, el perfil público, los DMs y Amigos. En Amigos, los
desconectados forman su propia sección y solo aparecen en "Todos".

### Pipeline de comandos de realtime (F2)

El layout compone `FrameHandlerRegistry`, `RealtimeCommandFactory`,
`RealtimeCommandExecutor` y `RealtimeCommandPipeline`, bajo el mismo provider de sesión.
El pipeline escucha la fuente y fija el origen `socket`; los eventos locales usan
`dispatch` con su origen explícito. El registro resuelve `(origin, type)`, el handler
valida el payload y construye un comando, y el ejecutor recibe ese comando y su contexto.
Tipos desconocidos, payloads inválidos y errores de construcción se descartan sin toast.

El ejecutor permite cuatro claves simultáneas por defecto y una ejecución por clave.
`coalesce` conserva solo la última intención pendiente: espera 250 ms de silencio y la
hace elegible como máximo un segundo después de la primera intención. `fifo` conserva
todos los efectos y su orden por clave, sin esa espera. La prioridad decide entre claves
elegibles; no interrumpe trabajo ni rompe el orden FIFO. Estos límites son configurables.
El orden de ejecución se define por clave. Los cupos del catálogo se aplican en el repositorio.

El contexto ofrece reloj, AbortSignal y `session.commit` para la escritura síncrona final.
Al disponer la sesión, el pipeline deja de recibir frames y el ejecutor cancela pendientes,
notifica cancelación, aborta la señal y completa sus resultados. Los comandos deben usar
el guard después del I/O para impedir escrituras tardías; ignorarlo permite efectos que
la infraestructura no puede revertir. Los resultados son `success`, `failed` o `cancelled`,
sin errores crudos ni replay, y un fallo no detiene la ejecución posterior.

El registro de producción incluye `thumbnail-refresh`. El handler valida username
y el UUID obligatorio, y crea un comando agrupable por usuario. El comando delega al
puerto `ThumbnailRefreshPort` con la sesión para cancelar I/O y proteger publicaciones.
El repositorio de perfiles públicos implementa ese puerto. Consulta la TN por
username, descarga los bytes de la respuesta vigente y confirma la escritura antes
de publicar el recorte y la URI. La entrada de caché admite una TN sin perfil y
comparte la cuota pública. Los resúmenes y los avisos comparten cuatro cupos por
usuario. Una respuesta de perfil anterior al aviso conserva la TN confirmada.
El [plan recuperable](pending/implementacion-notificaciones-tiempo-real.md) describe
el alcance restante de F3 y la reconciliación de F5.


### Recursos de perfil y suscripción al servidor visible

El repositorio público permite refrescar la metadata y la TN por separado, y
consultar el avatar original mediante su endpoint. El catálogo compone la
metadata y la TN para las vistas compactas. La apertura de un perfil añade el
original y compara la identidad de carga al asociar imágenes. Las escrituras
de metadata preservan la TN. Las revisiones de cada recurso protegen la última
respuesta confirmada frente a consultas anteriores.

Home informa al controlador de sesión el servidor activo. Al volver al inicio
o a mensajes directos informa `null`. El controlador envía `server.watch.set` por
el WebSocket compartido y correlaciona el ack y los errores por `requestId`.
Al reconectar vuelve a enviar el último servidor elegido. Un fallo explícito
muestra un aviso después de un rechazo o diez segundos sin confirmación. Los
reintentos automáticos usan el mismo controlador y son silenciosos.


### Reconciliación de miniaturas

El perfil propio consulta el intento pendiente o el avatar vigente y su miniatura
cada tres horas en primer plano. Los avisos de la cuenta activa pueden adelantar
la consulta. El registro de WebSocket descarta los avisos de miniatura de otras
cuentas antes de crear un comando.

Las superficies retienen los perfiles ajenos visibles para consultar su TN
cada tres horas. Una recarga de la página adelanta una consulta por perfil
visible. Las vistas que se abren por primera vez pueden cargar sus datos por
el camino habitual. Los refrescos del resumen reutilizan la TN vigente, y el
repositorio comparte las lecturas que se solicitan a la vez.

La reconexión conserva los plazos. Al volver a primer plano se procesan los
perfiles cuyo plazo venció. Ante un fallo se conserva la copia anterior y se
vuelve a intentar en el siguiente plazo. El reintento de suscripción al servidor
tiene su propio temporizador.
