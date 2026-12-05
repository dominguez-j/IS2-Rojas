# Resolución por plataforma

## Qué es

Expo/Metro resuelve archivos con sufijos de plataforma antes que el archivo base. Esto funciona como una macro de preprocesador: el código que importa un módulo **no contiene condicionales de plataforma**; la plataforma correcta se elige en tiempo de bundling.

Orden de resolución de Metro para un import `./tokenStorage`:

| Plataforma | Archivos probados (en orden) |
| ---------- | ---------------------------- |
| Android    | `tokenStorage.android.ts` → `tokenStorage.native.ts` → `tokenStorage.ts` |
| iOS        | `tokenStorage.ios.ts` → `tokenStorage.native.ts` → `tokenStorage.ts` |
| Web        | `tokenStorage.web.ts` → `tokenStorage.ts` |

## Regla de uso

- Usar `.web.ts` / `.native.ts` como extensión por defecto.
- Usar `.ios.ts` / `.android.ts` **solo** cuando iOS y Android realmente difieran entre sí.
- El importador consume una **API estable**: siempre `import {tokenStorage} from './tokenStorage'`, sin `Platform.OS` disperso.

## Ejemplo: almacenamiento de tokens

El `TokenStore` define una única interfaz:

```ts
// packages/auth/src/tokenStorage.ts  (base: tipos + fallback que lanza)
export type TokenStore = {
  getAccessToken(): string | null;
  getRefreshToken(): Promise<string | null>;
  setTokens(accessToken: string, refreshToken?: string): Promise<void>;
  clear(): Promise<void>;
};
```

Las implementaciones por plataforma exportan el **mismo** símbolo:

- `tokenStorage.native.ts` → `expo-secure-store` (Keychain/Keystore).
- `tokenStorage.web.ts` → cookie `HttpOnly` gestionada por el navegador (con `accessToken` solo en memoria).

```ts
// packages/auth/src/tokenStorage.native.ts
import * as SecureStore from 'expo-secure-store';

export const tokenStorage: TokenStore = {
  getAccessToken() { return accessToken; },
  async getRefreshToken() { return SecureStore.getItemAsync(KEY); },
  async setTokens(access, refresh) {
    accessToken = access;
    if (refresh) await SecureStore.setItemAsync(KEY, refresh);
  },
  async clear() {
    accessToken = null;
    await SecureStore.deleteItemAsync(KEY);
  },
};
```

```ts
// packages/auth/src/tokenStorage.web.ts
export const tokenStorage: TokenStore = {
  refreshTokenInCookie: true, // el refresh token lo guarda el navegador
  getAccessToken() { return accessToken; },
  async getRefreshToken() { return null; }, // JS no puede leer la cookie HttpOnly
  async setTokens(access) { accessToken = access; },
  async clear() { accessToken = null; },
};
```

`AuthProvider` y el `ApiClient` solo conocen la interfaz `TokenStore`; no saben si corren en web o native.

## TypeScript

TypeScript resuelve `./tokenStorage` contra el archivo **base** (`tokenStorage.ts`), que provee los tipos. Los archivos `.web.ts` y `.native.ts` son transformados por Metro/Babel y tipados por separado. Por eso la base debe exportar el mismo contrato que las variantes.

## Seguridad de almacenamiento web

En web el `refreshToken` viaja en una **cookie `HttpOnly` + `Secure` + `SameSite=Strict`** llamada `__session`, que setea el gateway. JavaScript no puede leerla, así que un XSS no puede robar la sesión de larga duración; el `accessToken` (15 min) se mantiene **en memoria**.

Al cerrar sesión, el cliente intenta `POST /api/v1/auth/logout` y registra `discordia.signedOut` en `localStorage`. Si el gateway no logra borrar la cookie, esa marca impide que el arranque haga un refresh silencioso y vuelva a Home. Un login nuevo elimina la marca.

El `Path` de la cookie tiene que cubrir `/api/v1/auth`. Si el gateway la setea con el path anterior (`/auth`), el navegador no la manda a `/api/v1/auth/refresh` y la sesión web no sobrevive a recargar la página. Se verifica en DevTools mirando el `Set-Cookie` de la respuesta de login.

- El cliente web manda `X-Client: web` y `credentials: 'include'` solo a las rutas de `BASE.AUTH` (`/api/v1/auth/*`, ver `ApiClient.send`). El gateway entonces devuelve el refresh en `Set-Cookie` y no en el body, y en refresh/logout lo lee de la cookie.
- En producción `/api/v1/auth/*` se pide al **mismo origen** (`EXPO_PUBLIC_AUTH_URL=/`) y Vercel lo reenvía al gateway (`vercel.json` → `rewrites` con `source: "/api/v1/auth/:path*"` hacia la URL del gateway). Sin eso la cookie sería de terceros (el dominio del front ≠ el del gateway) y Safari/incógnito la bloquearían. El nombre `__session` viene de Firebase Hosting, que solo dejaba pasar esa cookie; Vercel no tiene esa restricción, pero se mantiene para no romper sesiones existentes.
- CSRF: `SameSite=Strict` impide que otro sitio la envíe, y el gateway solo acepta la cookie junto con `X-Client: web`, un header que un sitio ajeno no puede agregar sin pasar el preflight de CORS.
- Mobile no cambia: no manda `X-Client`, así que sigue recibiendo y enviando el refresh token en el body.

En native se usa `expo-secure-store`, respaldado por Keychain (iOS) y Keystore (Android).

## Otros usos

El mismo mecanismo aplica a cualquier interacción que difiera de verdad entre plataformas (por ejemplo, un componente con ergonomía distinta en web y en mobile). La regla es la misma: API estable en el importador y variantes solo donde la interacción realmente cambia.

### Drag & drop de canales: misma API, gesto distinto

`DragDropSurface` (sidebar de canales) es otro caso:

| Archivo | Rol |
| --- | --- |
| `DragDropSurface.tsx` | Base: contrato `DragDropSurfaceProps` y fallback que solo renderiza `children` (lo usan los tests). |
| `DragDropSurface.web.tsx` | Web: HTML5 drag & drop con `onDrop`, indicador y reordenamiento por teclado. |
| `DragDropSurface.native.tsx` | Android/iOS: `Gesture.Pan().activateAfterLongPress(400)` con Gesture Handler; `ChannelDragProvider` mide los targets, resuelve el destino, hace auto-scroll y muestra el preview flotante. |

`ChannelSidebar` importa `./DragDropSurface` sin condicionales: Metro elige la variante. El `GestureHandlerRootView` que exige Gesture Handler está en `src/app/_layout.tsx`.


### Iconos: misma API, renderizador distinto

`packages/design-system/src/components/icons/`:

| Archivo | Rol |
| --- | --- |
| `Icon.tsx` | Base: exporta el contrato `IconProps` y renderiza con `@iconify/react` (web). |
| `Icon.native.tsx` | Variante native: mismo export `Icon`, renderiza con `@expo/vector-icons/MaterialIcons`. |
| `IconsMap.ts` | Catálogo compartido: `IconName`, `iconsMap` (nombres Iconify) y `nativeIconsMap` (glifos MaterialIcons) con las mismas llaves. |

La variante es inevitable: React Native no sabe dibujar el `<svg>`/`<span>` que devuelve Iconify, y la fuente nativa no existe en el DOM. El importador no cambia:

```tsx
<Icon name="home" color={colors.textMuted} width={20} height={20} />
```

Al registrar un nuevo icono se agregan las dos entradas en `IconsMap.ts`; `nativeIconsMap` está tipado contra `MaterialIcons.glyphMap`, así que un glifo inexistente falla en `npm run typecheck`.



### Recorte de avatar

`RecorteSurface` mantiene el mismo contrato en ambas plataformas. La variante web
usa Pointer Events con captura del puntero, rueda sin scroll de página y teclado.
La variante native usa PanResponder para arrastre y pinza. Ambas convierten sus
eventos a desplazamiento y zoom; `avatarRecorte` aplica los límites y convierte el
encuadre a los valores enteros que recibe el backend. La imagen original se conserva.
