# Discordia Frontend

Monorepo con el cliente **universal** de Discordia (web, Android e iOS) construido con Expo, Expo Router, React Native, React Native Web y TypeScript.

## Requisitos

- Node.js 22 (`nvm use`)
- Android Studio / SDK para Android
- Xcode para iOS (solo macOS)

## Instalación

```bash
cp apps/client/.env.example apps/client/.env
npm install
```

El ejemplo apunta al API Gateway desplegado en Azure Container Apps. Para usar otro gateway, modificá `EXPO_PUBLIC_API_URL` en `apps/client/.env`. Para que aparezca el botón "Continuar con Google", completá los `EXPO_PUBLIC_GOOGLE_*_CLIENT_ID` (ver [Entornos y configuración](docs/environments.md)).

## Ejecutar el frontend

```bash
npm run web          # navegador
npm run android      # emulador Android
npm run ios          # simulador iOS (solo macOS)
```

Para abrir el frontend mobile en un teléfono durante el desarrollo:

1. Instalá Expo Go en el teléfono.
2. Conectá el teléfono y la computadora a la misma red Wi-Fi.
3. En `apps/client/.env`, configurá `EXPO_PUBLIC_API_URL` con la IP de la computadora, por ejemplo `http://192.168.1.20:8080`. No uses `localhost` desde un teléfono físico.
4. Ejecutá `npm run dev` y escaneá con Expo Go el QR que muestra la terminal.

El gateway debe escuchar en `0.0.0.0` para que el teléfono pueda acceder. Si Expo Go no encuentra el servidor por la red local, probá `npm run dev -- --tunnel`.

El login con Google no funciona en Expo Go: para probarlo en el teléfono usá la APK (ver "Generar APK Android") o una development build.

## Calidad

```bash
npm run typecheck
npm run lint
npm run test
npm run check        # todo junto
```

## Generar frontend web estático

```bash
npm run build:static
```

El resultado queda en `apps/client/dist` y puede publicarse en un hosting estático. `npm run build:web` hace exactamente lo mismo (es el alias que usa CI en `.github/workflows/ci.yml`).

### Deploy en Vercel

Cada push a `chore/migracion-vercel` ejecuta `.github/workflows/vercel-deploy.yml`: instala dependencias, genera la web estática y publica `apps/client/dist` en producción del proyecto `discordorbs` de Vercel (lo crea por API la primera vez). Las reglas de reenvío (`/api/v1/auth/*` al gateway e `/invite/:token`) están en `vercel.json`, que el workflow copia al `dist` antes de publicar. El proyecto no se conecta a GitHub porque el plan Hobby no admite repos de organizaciones.

El repositorio de GitHub necesita, en `Settings > Secrets and variables > Actions`:

- Secret `VERCEL_TOKEN`: token de Vercel (`Account Settings > Tokens`).
- Variable `API_GATEWAY_URL`: URL del gateway con la que se compila la web.

## Generar APK Android

La APK se construye en la nube con EAS, así que la primera vez necesitás una cuenta de Expo:

```bash
npx eas-cli login
npm run build:android:apk
```

Si el proyecto todavía no está vinculado a Expo, EAS va a ofrecer crearlo o asociarlo durante la primera ejecución. Al terminar muestra una URL desde la que se descarga la APK instalable.

Los perfiles `apk` y `production` de `apps/client/eas.json` ya apuntan al API Gateway de Azure. Si cambia el gateway, actualizá esa URL antes de volver a compilar.

Otros formatos disponibles:

```bash
npm run build:android:aab   # AAB de producción para Play Store
```

Para compilar la APK en la máquina, sin usar el servicio de build de EAS, se necesita Linux o macOS y el entorno nativo de Android configurado:

```bash
cd apps/client
npm run build:android:apk:local
```

## Documentación

- [Arquitectura](docs/architecture.md)
- [Convenciones de caché y ventanas](docs/cache-conventions.md)
- [Componentes del design system](docs/design-system-components.md)
- [Guía de hooks y componentes](docs/guia-hooks-y-componentes.md)
- [Entornos y configuración](docs/environments.md)
- [Resolución por plataforma](docs/platform-resolution.md)
- [Guía para agentes](AGENTS.md)
