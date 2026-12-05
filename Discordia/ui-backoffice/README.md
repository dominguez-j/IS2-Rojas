# Discordia Backoffice

Cliente web de administración de la plataforma Discordia. Está destinado exclusivamente a usuarios con rol global `STAFF`.

## Stack

- React 19
- React Router 8 en Framework Mode y configuración SPA
- TypeScript 5
- Vite 8
- Tailwind CSS 4

Las versiones del proyecto se mantienen fijas en `package.json`.

## Desarrollo local

```bash
npm install
npm run dev
```

La aplicación queda disponible en `http://localhost:5173`.

Configurá la URL pública del API Gateway copiando `.env.example` a `.env`:

```bash
VITE_API_URL=http://localhost:8080
```

El access token se conserva únicamente en memoria. El refresh token se mantiene en la cookie
`HttpOnly` independiente `__backoffice_session`, emitida por el gateway cuando el cliente envía
`X-Client: backoffice`; nunca queda disponible para JavaScript ni pisa la sesión de la aplicación
principal. Ante varios `401` concurrentes, el cliente comparte una única rotación.

En producción, `VITE_API_URL` apunta al Gateway de Azure. Las rutas de autenticación usan
`VITE_AUTH_URL=/` y Vercel las reenvía al gateway mediante `vercel.json`, por lo que la cookie
`SameSite=Strict` sigue siendo de primera parte para el navegador.

## Verificaciones

```bash
npm run typecheck
npm run build
```

## Alcance

El alcance funcional y los contratos previstos están documentados en [`docs/backoffice-mvp.md`](docs/backoffice-mvp.md).

La aplicación consume los contratos administrativos del API Gateway para usuarios y servidores,
incluidos los expedientes consolidados de investigación y la eliminación permanente de
servidores por parte del staff.

## Deploy en Vercel

Cada push a `chore/migracion-vercel` ejecuta `.github/workflows/vercel-deploy.yml`, valida
TypeScript, genera la SPA y publica `build/client` en producción del proyecto
`discordorbs-backoffice` de Vercel (lo crea por API la primera vez). El proyecto no se conecta a
GitHub porque el plan Hobby no admite repos de organizaciones. El repositorio necesita en GitHub
Actions:

- `VERCEL_TOKEN` como secret (`Account Settings > Tokens` en Vercel);
- `API_GATEWAY_URL` como variable, con el origen del Gateway de Azure.

`vercel.json` reenvía `/api/v1/auth/*` al Gateway de Azure y conserva el fallback de la SPA a
`index.html`; el workflow lo copia junto al build antes de publicar. El origen del proyecto
(`https://discordorbs-backoffice.vercel.app`) tiene que estar en `CORS_ALLOWED_ORIGINS` del Gateway
de Azure para las consultas administrativas que usan el access token.
