# ADR-011 — Migración a Azure y Vercel con GCP como respaldo

**Estado:** Aprobado

**Proyecto:** Discordia

## Contexto

El despliegue planteado en el ADR-006 (una VM de Compute Engine con Docker Compose) no se llegó a usar. El backend terminó en **Cloud Run** de GCP, deployado por triggers de **Cloud Build** sobre `main`, y el cliente web en **Firebase Hosting**.

Después se decidió mover el backend a **Azure** y los frontends fuera de Firebase. La migración se hace de a poco: algunos servicios ya corren en Azure y otros todavía no. Mientras tanto, GCP tiene que seguir funcionando completo, para poder volver atrás si algo falla.

Los frontends se movieron primero a **Netlify** y después a **Vercel**. Netlify en el plan gratis cobra 15 de 300 créditos mensuales por cada deploy a producción (unos 20 deploys por mes), y los créditos se agotaron. Además, Netlify no dejó usar el dominio `orbs.devs.surf`, porque otro equipo de Netlify maneja `devs.surf` con Netlify DNS.

## Decisión

### 1. Dos destinos en paralelo, separados por rama

- **`main` despliega en GCP** (Cloud Run, región `us-central1`) con los triggers de Cloud Build de cada repo. Es el entorno completo y el camino de vuelta atrás.
- **`chore/deploy-azure` despliega en Azure** con el workflow `deploy-azure.yml` de GitHub Actions: build, push a Azure Container Registry y actualización de la Container App. Aplica en api-gateway, user-service, server-service, voice-service y payments-service.
- **Frontends:** `chore/migracion-vercel` publica en Vercel con el workflow `vercel-deploy.yml`, en ui-frontend (`https://discordorbs.vercel.app`) y en ui-backoffice (`https://discordorbs-backoffice.vercel.app`). `main` sigue publicando donde estaba: el cliente web en Firebase Hosting y el backoffice en Netlify.

### 2. Ramas base durante la migración

En los repos que migran, el trabajo nuevo sale de la rama `chore` y los PRs apuntan a ella, no a `main`:

| Repo | Rama base |
|---|---|
| api-gateway, user-service, server-service, voice-service, payments-service | `chore/deploy-azure` |
| ui-frontend, ui-backoffice | `chore/migracion-vercel` |
| messaging-service, notifications-service, bucket-and-images-processor, docs | `main` |

`chore/migracion-netlify` de ui-frontend deja de usarse (su deploy a Netlify queda sin créditos); el trabajo nuevo va a `chore/migracion-vercel`.

Mergear a `main` por error lleva toda la migración a GCP. Ya pasó una vez y hubo que revertirlo.

### 3. Servicios que solo existen en GCP

messaging-service, notifications-service y bucket-and-images-processor (Files Service) siguen solo en Cloud Run. Las funciones que dependen de ellos no están completas en Azure; por ejemplo, sin el Files Service no se validan avatares, emojis ni íconos de servidor.

### 4. Recursos de Azure

Grupo de recursos `rg-discordia`:
- Container Apps Environment y una Container App por servicio;
- Azure Container Registry;
- Key Vault para los secretos;
- identidades administradas;
- workspace de Log Analytics.

### 5. Frontends en Vercel

- **Plan Hobby, sin conexión a GitHub.** Hobby no admite conectar repos de organizaciones, así que el build corre en GitHub Actions y la CLI de Vercel publica el resultado. El proyecto se crea por API la primera vez que corre el workflow.
- **Login en el mismo origen.** `vercel.json` reenvía `/api/v1/auth/*` al gateway de Azure, así la cookie HttpOnly del refresh token es de primera parte. Si cambia la URL del gateway, hay que actualizarla en `vercel.json` y en la variable `API_GATEWAY_URL` del repo.
- **Deploy sin datos de Git.** El workflow publica una copia del build fuera del repo. Si la CLI adjunta los datos del commit, Vercel rechaza los commits de quien no es dueño de la cuenta, porque Hobby no admite colaboradores. El commit queda registrado como metadato del deploy.
- **CORS.** El origen de cada proyecto de Vercel está en `CORS_ALLOWED_ORIGINS` del gateway de Azure.

## Consecuencias

### Positivas

- La migración es reversible: `main` mantiene GCP funcionando.
- Cada servicio migra por separado, sin una fecha de corte única.
- Vercel no cobra por deploy: el plan Hobby permite 100 deploys por día.

### Negativas

- Hay dos configuraciones por servicio: secretos y variables en Cloud Run y en Key Vault / Container Apps.
- Un cambio que deba llegar a los dos entornos se tiene que mergear en las dos ramas.
- Mientras convivan, las funciones que dependen de servicios que solo están en GCP no andan en Azure.
- La observabilidad está partida: Grafana Alloy y Loki en GCP, Log Analytics en Azure.
- El plan Hobby de Vercel es de un solo usuario y para uso no comercial: solo el dueño de la cuenta ve el panel, y publicar sin datos de Git esquiva un control que Vercel reserva para el plan Pro.

## Alternativas consideradas

- **Migrar todo de una vez:** descartado; sin camino de vuelta atrás, una falla dejaba todo caído.
- **Un solo `main` con deploy a los dos clouds:** descartado mientras dure la migración, porque cada cambio de infraestructura de Azure afectaría al entorno que hoy funciona.
- **Netlify para los frontends:** usado primero y abandonado por el límite de créditos y el bloqueo del dominio.
- **Cloudflare Pages:** no limita deploys ni colaboradores, pero el reenvío del login necesita una Function propia. Queda como alternativa si Vercel deja de servir.
- **Azure Static Web Apps:** el reenvío a una Container App requiere el plan Standard (pago).
