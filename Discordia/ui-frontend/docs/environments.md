# Entornos y configuración

## Separación: plataforma vs entorno

La configuración distingue dos ejes que **no deben mezclarse**:

- **Plataforma**: web / native (Android / iOS). Se resuelve con archivos `.web.ts` / `.native.ts` (ver `docs/platform-resolution.md`).
- **Entorno**: `development` / `staging` / `production`. Se resuelve con variables de entorno `EXPO_PUBLIC_*`.

Una misma build nativa o web puede apuntar a cualquier entorno cambiando las variables al momento de construir.

## Variables de entorno

Todas las variables se leen a través de `@discordia/config`. La única URL de backend es la del gateway: `EXPO_PUBLIC_AUTH_URL` solo cambia el **origen** desde el que se piden las rutas de auth en web, que terminan igual en el gateway.

| Variable | Requerida | Descripción |
| -------- | --------- | ----------- |
| `EXPO_PUBLIC_API_URL` | Sí | URL base del API Gateway (`getApiBaseUrl()`). |
| `EXPO_PUBLIC_ENVIRONMENT` | No | `development` (default), `staging` o `production`. |
| `EXPO_PUBLIC_ACCOUNT_SWITCHER_ENABLED` | No | Habilita la autenticación por instalación. Requiere GW con `ACCOUNT_SWITCHER_ENABLED=true`. Con `false` se usa el flujo de sesión única. |
| `EXPO_PUBLIC_ACCOUNT_PUSH_ENABLED` | No | Conecta el registro push multicuenta a GW y NS tras habilitar el entorno en NS. Requiere el selector y el push de la plataforma. |
| `EXPO_PUBLIC_IDLE_TIMEOUT_MS` | No | Inactividad (en ms, mínimo 10000) tras la cual el estado pasa a Ausente automáticamente. Sin valor: 5 minutos. |
| `EXPO_PUBLIC_PUSH_MUTES_ENABLED` | No | Habilita las preferencias de silencio de notificaciones push en web y Android. |
| `EXPO_PUBLIC_ANDROID_PUSH_ENABLED` | No | Habilita el registro push en Android y la configuración nativa de Expo Notifications. Para compilar Android con push, proveé `GOOGLE_SERVICES_JSON` o `apps/client/google-services.json`. |
| `EXPO_PUBLIC_WEB_PUSH_ENABLED` | No | Habilita el registro Web Push del navegador. Requiere HTTPS y la clave pública VAPID. |
| `EXPO_PUBLIC_WEB_PUSH_VAPID_PUBLIC_KEY` | Web Push | Clave pública VAPID, segura para exponer en el bundle web. Debe corresponder a la clave privada configurada en Notifications Service. |
| `EXPO_PUBLIC_AUTH_URL` | No | Solo web. Origen de `/api/v1/auth/*` (`getAuthBaseUrl()`). Si se omite se usa `EXPO_PUBLIC_API_URL`. En producción vale `/`: Vercel reenvía `/api/v1/auth/*` al gateway (`vercel.json`) para que la cookie del refresh token sea de primera parte (ver `docs/platform-resolution.md`). Native la ignora. |
| `EXPO_PUBLIC_GOOGLE_WEB_CLIENT_ID` | No | Client ID OAuth de Google para web (`getGoogleOAuthClientIds()`). |
| `EXPO_PUBLIC_GOOGLE_ANDROID_CLIENT_ID` | No | Client ID OAuth de Google para Android. |
| `EXPO_PUBLIC_GOOGLE_IOS_CLIENT_ID` | No | Client ID OAuth de Google para iOS. |
| `EXPO_PUBLIC_WEB_URL` | No | Solo native. URL pública del cliente web (`getPublicWebUrl()`), para armar links de invitación que se abran desde cualquier dispositivo. Si se omite, el link es el deep link de la app (`discordia://invite/...`), que no se abre desde otro dispositivo. Web la ignora: usa su propio origen. Solo está en `eas.json`: para una build local hay que exportarla antes de compilar. |

El selector de cuentas, el push multicuenta, los silencios y el push de Android y web quedan habilitados si su flag se omite. Para apagar un flujo, configurá su flag en `false` al compilar. En Vercel, el workflow toma estos valores de las variables del repositorio de GitHub. El simulador de push sigue siendo optativo en desarrollo.

Los client IDs de Google son públicos (Google los expone en el navegador), no secretos. Si falta el de la plataforma actual, el botón "Continuar con Google" no se muestra. Dónde se configura cada variable:

| Variable | `.env` local | `eas.json` (development, apk, production) | Workflow de Vercel |
| -------- | ------------ | ----------------------------------------- | -------------------- |
| `EXPO_PUBLIC_API_URL` | ✓ | ✓ | ✓ |
| `EXPO_PUBLIC_ENVIRONMENT` | ✓ | ✓ | ✓ |
| `EXPO_PUBLIC_PUSH_MUTES_ENABLED` | opcional | opcional | variable de GitHub |
| `EXPO_PUBLIC_ACCOUNT_SWITCHER_ENABLED` | opcional | opcional | variable de GitHub |
| `EXPO_PUBLIC_ACCOUNT_PUSH_ENABLED` | opcional | opcional | variable de GitHub |
| `EXPO_PUBLIC_ANDROID_PUSH_ENABLED` | opcional | opcional | — |
| `EXPO_PUBLIC_WEB_PUSH_ENABLED` | opcional | opcional | variable de GitHub |
| `EXPO_PUBLIC_WEB_PUSH_VAPID_PUBLIC_KEY` | opcional | — | ✓ |
| `EXPO_PUBLIC_AUTH_URL` | — | — | `/` |
| `EXPO_PUBLIC_GOOGLE_WEB_CLIENT_ID` | ✓ | — | ✓ |
| `EXPO_PUBLIC_GOOGLE_ANDROID_CLIENT_ID` | ✓ | ✓ | — |
| `EXPO_PUBLIC_GOOGLE_IOS_CLIENT_ID` | ✓ | ✓ | — |
| `EXPO_PUBLIC_WEB_URL` | — | ✓ | — |

Para la configuración del lado de Google Cloud ver "Login con Google" en `docs/architecture.md`.

Reglas:

- No llamar directamente a microservicios. Todo pasa por el gateway.
- No usar `localhost` como valor de producción.
- No incluir secretos ni credenciales en los archivos `.env` (solo variables `EXPO_PUBLIC_*`, que son visibles en el bundle del cliente).

### Notificaciones en el perfil web

En el perfil propio, `Notificaciones de esta cuenta en este navegador`
controla la pausa de Web Push para la cuenta activa. El interruptor aparece
cuando NS confirma el registro. Si falta permiso o el registro falla, el
perfil explica el estado y permite activarlo o reintentarlo cuando corresponde.
El control requiere Web Push habilitado, una clave pública VAPID y un navegador
compatible. En sesión única usa la instalación web y en multicuenta usa la
asociación de la cuenta.

## Archivos de entorno

- `apps/client/.env.example`: plantilla versionada, sin secretos. Copiala a `apps/client/.env`.
- `apps/client/.env`: archivo local **no versionado** (ver `.gitignore`).
- `apps/client/.env.production`: archivo opcional e ignorado para valores de un export local de producción.

```bash
cp apps/client/.env.example apps/client/.env
```

Expo reemplaza las variables `EXPO_PUBLIC_*` en el bundle en tiempo de build. El helper `getApiBaseUrl()` de `@discordia/config` valida que `EXPO_PUBLIC_API_URL` esté definida y falla temprano con un mensaje claro si falta.

## URL del gateway y dispositivos físicos

Para desarrollo local, el gateway suele correr en `http://localhost:8080`. Eso funciona en un **emulador** (Android) o en el **navegador web** de la misma máquina, pero **no desde un dispositivo físico**.

Para probar desde un teléfono real:

1. Asegurate de que el teléfono y la máquina estén en la misma red (Wi-Fi).
2. Descubrí la IP de tu máquina en esa red (ej. `ip addr` o `ifconfig`), por ejemplo `192.168.1.20`.
3. Configurá el gateway para escuchar en `0.0.0.0` (no solo en `127.0.0.1`).
4. En `apps/client/.env`:

   ```bash
   EXPO_PUBLIC_API_URL=http://192.168.1.20:8080
   ```

5. Reiniciá el bundler (`npm run dev`) para que tome la nueva variable.

> Importante: la IP debe ser alcanzable desde el dispositivo. Los firewalls o VPNs pueden bloquear el puerto.

## Comandos por plataforma

Desde la raíz del monorepo:

```bash
npm install          # instala dependencias de todos los workspaces

npm run dev          # Expo dev server (equivale a npm run start)
npm run web          # corre en el navegador
npm run android      # abre en emulador Android
npm run ios          # abre en simulador iOS (requiere macOS)
```

## Iconos de la aplicación

La marca es la capibara de Discordia con un globo de chat. Es la misma imagen en
toda la app: icono, favicon, notificaciones web, `Brand` y `DiscordiaMascot` del
design system. Si cambia, hay que reemplazar todos estos archivos juntos para que
no conviva con la anterior.

- `packages/design-system/assets/images/discordia-mascot.png`: capibara
  transparente de 512 × 512, recortada al dibujo, que usan `DiscordiaMascot` y
  `Brand` (welcome, login y registro, botón de inicio de la barra de servidores).
- `apps/client/assets/images/icon.png`: icono completo de 1024 × 1024 para la
  aplicación y iOS, sobre el fondo oscuro de la app.
- `apps/client/assets/images/adaptive-icon.png`: foreground transparente de
  1024 × 1024 para el icono adaptativo de Android; Expo aplica el fondo oscuro
  configurado en `app.json`. El dibujo queda dentro de la zona segura central.
- `apps/client/assets/images/favicon.png`: favicon web transparente de 48 × 48.
  El export web genera `favicon.ico` a partir de este archivo.
- `apps/client/public/notification-icon.png`: icono de 192 × 192 de las
  notificaciones push web (`push-service-worker.js`).

Las imágenes van cuantizadas a 256 colores: la capibara es un dibujo plano y así
pesan entre 5 y 21 KB en vez de cientos.

Si se agrega un módulo nativo (como `expo-audio` para `useUiSound`), Android e
iOS necesitan una build nueva (APK, development build o EAS); Expo Go y las
builds viejas no lo incluyen.

Las rutas de estos assets se configuran en `apps/client/app.json`.

## Build de producción

```bash
npm run build:static # exporta la web estática a apps/client/dist
```

`npm run build:web` es un alias equivalente (mismo destino `apps/client/dist`); CI usa ese y el deploy de Vercel usa `build:static`.

CI y el despliegue a Vercel reciben `EXPO_PUBLIC_API_URL` desde la variable `API_GATEWAY_URL` de GitHub Actions. Para un export local, configurá la URL en `apps/client/.env` o pasala por el entorno. El proxy local lee esa URL desde `apps/client/.env` y permite elegir otro destino con `PROXY_TARGET`.

El export web usa `web.output = "static"` en `apps/client/app.json`, por lo que el contenido de `apps/client/dist` puede publicarse en un hosting estático.

### Android

El APK se genera con EAS usando `apps/client/eas.json`:

```bash
npm run build:android:apk # APK instalable para pruebas internas
npm run build:android:aab # AAB de producción para Play Store
```

Si tenés Android SDK/Gradle configurados localmente, también podés compilar sin la nube de EAS desde la app:

```bash
cd apps/client
npm run build:android:apk:local
```

### iOS

iOS **requiere macOS con Xcode**. No puede compilarse en Linux/Windows. En macOS, `npm run ios` usa el simulador. Para un device real se necesita una development build (`npx expo run:ios`) o Expo Go.

### Login con Google en el teléfono

El login con Google **no funciona en Expo Go**: Google vuelve a la app con el scheme propio `com.discordiamobile`, que Expo Go no registra. Para probarlo hace falta una build de la app: la APK (`npm run build:android:apk`), una development build (perfil `development` de `eas.json`) o una compilación local desde Android Studio.

## Web local con el proxy CORS

Para probar la web local contra el Gateway desplegado, corré
`npm run dev:proxy` en una terminal y `npm run web:proxy` en otra. El proxy
escucha en `localhost:8787` y agrega los headers CORS que necesita Expo Web.

### Registro de notificaciones push en localhost

Un `204` en `/api/v1/notifications/destinations/{id}` confirma el destino. El
cliente también debe leer el header `ETag` que identifica su versión y completar
la asociación con la cuenta. Si el proxy reenvía el header sin incluirlo en
`Access-Control-Expose-Headers`, el navegador muestra el `204` en DevTools pero
JavaScript no puede leer la versión. El modal de activación queda en error.

El proxy expone `ETag` para las respuestas del destino y de la asociación.
Después de actualizar el script, reiniciá `npm run dev:proxy` y recargá la
página. La asociación debería devolver `200` con `active: true` y
`paused: false`.

## Entornos de staging / producción

Para apuntar a un entorno distinto, definí las variables al construir:

```bash
EXPO_PUBLIC_ENVIRONMENT=production \
EXPO_PUBLIC_API_URL=https://api-gateway.redmushroom-aeb6bfc7.brazilsouth.azurecontainerapps.io \
npm run build:static
```

Los perfiles `apk` y `production` de `apps/client/eas.json` también definen la URL pública de producción. Las variables `EXPO_PUBLIC_*` son visibles dentro de la aplicación compilada.
