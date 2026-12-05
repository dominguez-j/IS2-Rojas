# AGENTS.md — Discordia Frontend (monorepo universal)

## Propósito

Este repositorio contiene el cliente **universal** (web + Android + iOS) de **Discordia** usando Expo, Expo Router, React Native, React Native Web, TypeScript y npm workspaces.

No es un repositorio nuevo por cada plataforma: web y mobile comparten el mismo código bajo `apps/client`. Los repos anteriores (`discordia-react-mobile`, `react-web-template`) son históricos y **no deben modificarse**.

## Antes de modificar código

1. Leer `docs/architecture.md`, `docs/environments.md` y `docs/platform-resolution.md`.
2. Inspeccionar la implementación actual antes de crear componentes, hooks, repositories o dependencias.
3. Reutilizar patrones existentes antes de introducir alternativas.
4. Mantener los cambios acotados a la tarea.
5. Para cambios de interfaz, seguir `.agents/skills/frontend-design-system/SKILL.md` antes de diseñar o crear componentes.

### Reglas que ya falla `npm run lint` (no dependen de acordarse)

- **Scroll vertical de una vista**: usá `CustomScroll` de `@discordia/design-system`, no `ScrollView` de react-native. Además del indicador propio, aplica `automaticallyAdjustKeyboardInsets` en iOS; con `ScrollView` pelado el teclado tapa el campo enfocado. `eslint` bloquea el import (el único límite es el scroll **horizontal**, que sí va con `ScrollView`).
- **Raíz de pantalla**: usá `Screen` del design system, que envuelve en `SafeAreaView`. No apliques `insets` a mano: es fácil olvidar el inset inferior y el contenido se va por debajo de la barra de gestos.
- **Panel lateral adaptable** (columna que en compacto ocupa lo que resta): el override debe anular `width` con `undefined` y crecer con flex (`flexGrow/flexShrink`), nunca con `width: '100%'`; si no, el `width` fijo del estilo base no se resetea.
- **Botones primarios de un formulario**: en un footer fijo fuera del scroll, para que no requieran scroll.
6. Antes de crear un hook, componente o helper compartido, buscar si ya existe: grep por nombre **y** por funcionalidad en `packages/design-system/src` y en `apps/client/src/shared/`. No duplicar archivos entre capas; si hay dos copias, unificarlas (ver `docs/architecture.md`, "Límites del código compartido").
7. Al dejar de usar o reemplazar una pieza, borrarla en el mismo cambio (nada de código huérfano "por si acaso"). Excepción: los repositories HTTP de endpoints todavía inexistentes, que se dejan sin componer **con su `TODO`** indicando dónde se compone.
8. **Toda feature debe funcionar en web y mobile.** Si implementás algo para web, también debe funcionar en Android/iOS sin cambios. Usá `.web.ts`/`.native.ts` solo cuando la interacción realmente difiera (ver `docs/platform-resolution.md`). No escribas código que asuma `window`, `document` o APIs web sin fallback.

## Stack y versiones

- Expo SDK 57 (tooling oficial). No mezclar versiones arbitrarias; usar `npx expo install <pkg>` para módulos nativos compatibles.
- React 19.2.3, React Native 0.86.3, Expo Router (file-based routing), TypeScript.
- npm workspaces (hoisting). El lockfile (`package-lock.json`) se versiona.
- Node 22 (`.nvmrc`).

## Arquitectura

- **MVVM**: View → ViewModel → contratos/modelos → adaptadores (data).
- **Feature-first**: `apps/client/src/features/<feature>/{model,data,viewmodel,view,__tests__}`.
- **Paquetes**: `contracts` (tipos/validaciones), `config` (env), `api-client` (HTTP + refresh), `auth` (sesión), `design-system` (tokens/componentes).

Reglas de capas:

- La View no hace `fetch` ni accede al almacenamiento.
- El ViewModel coordina estado y consume contratos de repository; no renderiza JSX.
- La Data implementa repositories y encapsula HTTP (`ApiClient`) y mapeo de errores.
- La composición de dependencies ocurre en las rutas (`src/app/*.tsx`), no dentro de las features.

## Comentarios

- Un comentario explica **componentes o partes complejas**: qué hace una pieza, por qué existe una decisión o qué es contraintuitivo en el flujo.
- No se comenta el código autoexplicativo ni se repite la firma del método (`// llama al backend`, `// setea el estado`).
- Si un comentario no agrega una idea que no está en el código, se borra.

## Mocks y endpoints pendientes

- Todo código mockeado lleva un `TODO:` que diga **qué falta reemplazar y contra qué** (p. ej. `TODO: reemplazar por HttpCreateCategoryRepository cuando exista POST /servers/categories`). Un mock sin `TODO` es deuda y se marca antes de cerrar la tarea.
- Si el usuario define que un endpoint **todavía no existe**, se implementa **todo el flujo mockeado**: contrato en `contracts`, repository mock que satisface el mismo contrato de la feature, UI, tests y `TODO`s de reemplazo. El repository HTTP puede quedar listo con sus tests, pero no se compone en la ruta.
- Cuando el endpoint salga, el cambio se acota al composition root (`src/app/*.tsx`) y a los contratos: se swapea el repository mock por el HTTP y se consume el GET real.
- Ejemplo vigente: mensajes y mensajes directos (`MockMessageRepository` → `HttpServerRepository`, ver `docs/architecture.md`).

## Plataforma y entorno

- Resolución por plataforma con `.web.ts` / `.native.ts` (y `.ios.ts`/`.android.ts` solo si difieren). El importador usa una API estable, sin `Platform.OS` disperso.
- Entorno mediante `EXPO_PUBLIC_*`, leído siempre a través de `@discordia/config` (lista completa en `docs/environments.md`). La única URL de backend es el gateway (`EXPO_PUBLIC_API_URL`; en web, `EXPO_PUBLIC_AUTH_URL` solo cambia el origen de las rutas de auth). No llamar a microservicios directamente; todo pasa por el gateway.
- Las rutas del gateway se definen **solo** en `packages/api-client/src/endpoints.ts` (`Endpoints`); no armar paths a mano.
- No introducir secretos. No usar `localhost` como valor de producción.

## Autenticación

- `AuthProvider`/`useAuth` (paquete `auth`) maneja la sesión.
- `accessToken` en memoria; `refreshToken` en SecureStore (native) o en una cookie `HttpOnly` `__session` que maneja el navegador (web, ver `docs/platform-resolution.md`).
- El `ApiClient` adjunta `Authorization: Bearer`, y ante un `401` refresca una vez (una promesa compartida), rota tokens y reintenta una única vez.
- `signOut` llama al gateway, limpia la sesión y vuelve a login (rutas protegidas con `Stack.Protected`).

## Rutas

Expo Router con `src/app` como raíz. `_layout.tsx` envuelve todo en `AuthProvider` y define los guards con `Stack.Protected`:

- **Protegidas** (requieren sesión): `home`, `create-server`, `create-channel`, `create-category`, `invite-server` (las cuatro últimas como `transparentModal`), `roles`, `server-settings`, `channel-settings` y `points` (compra de puntos con Mercado Pago).
- **Públicas** (sin sesión): `welcome`, `login`, `register`, `forgot-password`, `recover-password`.
- **Sin guard**: `invite/[token]`, el destino del link de invitación. Abre con o sin sesión; sin sesión ofrece login (`/login?next=/invite/...`) y vuelve a la invitación.
- `index` redirige a `/home` o `/welcome` según `status`.
- `+native-intent` (solo native) descarta el deep link `oauthredirect` con el que Google vuelve a la app, para que Expo Router no navegue a una ruta inexistente.

## Comandos

```bash
npm install
npm run dev        # expo start
npm run web
npm run android
npm run ios        # requiere macOS/Xcode
npm run build:static # export web estática a apps/client/dist (build:web hace lo mismo)
npm run typecheck
npm run lint
npm run test
npm run check      # typecheck + lint + test
```

## Antes de finalizar una tarea

1. `npm run typecheck`.
2. `npm run lint`.
3. `npm run test`.
4. Si tocaste routing/bundling: `npm run build:static`.
5. Verificar que no haya secretos ni archivos generados versionados.
6. Confirmar que View, ViewModel, Model y Data mantienen sus responsabilidades.
7. Confirmar que las integraciones respeten los contratos reales (gateway y user-service, solo lectura).
8. Confirmar que todo mock quedó marcado con su `TODO` y que los comentarios explican piezas complejas, no código obvio.
9. Confirmar que no quedó código sin uso: todo archivo nuevo tiene al menos un consumidor más allá de sus tests, y lo que quedó pendiente de un endpoint tiene su `TODO` (ver "Código sin uso" en `docs/architecture.md`).

## Control de bucles

- Si la misma acción (lectura, búsqueda, edición o comando) se repite **5 veces** sin obtener un resultado nuevo, hay un **bucle**. Detenerse inmediatamente.
- Antes de repetir, cambiar de estrategia: releer el archivo completo, usar un enfoque distinto o pedir aclaración al usuario.

## Git y alcance

- Cambios pequeños y relacionados.
- No migrar de arquitectura como efecto secundario.
- No crear repos remotos ni hacer push sin autorización.
- No copiar `node_modules` ni `.git` de otros repos.
