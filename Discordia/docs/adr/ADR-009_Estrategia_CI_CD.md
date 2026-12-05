# ADR-009 — Estrategia de CI/CD

**Estado:** Aprobado (el CD cambió, ver «Estado actual»)

**Proyecto:** Discordia

## Contexto

Discordia es un sistema de microservicios en multi-repo (ver `ESTRUCTURA-DEL-REPOSITORIO.md`) que requiere automatizar la validación y el despliegue para garantizar calidad y detección temprana de regresiones.

Se necesita:
- Correr tests automáticamente ante cada pull request.
- Bloquear merges ante fallas en los tests.
- Desplegar automáticamente al entorno productivo desde el branch principal.
- Garantizar que la rama principal esté ejecutable en todo momento.

## Decisión

### 1. Integración Continua (CI)

El CI se ejecutará automáticamente ante cada pull request a la rama principal. Está prohibido pushear directo a `main` (branch protection del template): solo se mergea vía PR.

Pipeline por repo (ver `ADR-010_Estrategia_Testing.md` y `adr/ADR-005_Contratos_API.md`):
1. Lint/formato: `Spotless` (Java) / `Ruff` (Python) + `pre-commit`.
2. Unit tests: `JUnit5 + Mockito` / `Pytest`, con gate de cobertura 70% (`JaCoCo`).
3. Integration tests con `Testcontainers` (`PostgreSQL Neon`, `Redis Upstash`, `RabbitMQ CloudAMQP`), respetando DB por servicio.
4. Contract tests: extracción OpenAPI 3.1 (`springdoc-openapi` / `Pydantic`) + `Schemathesis` property-based + `oasdiff` (diff vs `main` para breaking changes).
5. SAST con `Semgrep`.
6. Smoke de healthchecks diferenciados: `/livez` (liveness local) y `/readyz` (readiness con dependencias).

Ante fallas en cualquier etapa, el pipeline quedará en rojo y **bloqueará el merge** a la rama principal.

### 2. Despliegue Continuo (CD)

Ver `adr/ADR-006_Deploy_Nube.md`. El despliegue es automático desde el branch principal, diferenciado por target:

- **Backend + Gateway:** `GCE` con `Docker`/`Docker Compose` vía `GitHub Actions` 
- **Frontends web + backoffice:** `Cloudflare Pages` con deploy continuo en cada push a `main` + dominio `Name.com`.
- **Mobile:** compilación `APK` (React Native) descargable, no auto-deploy a store.
- **Secretos:** credenciales multi-proveedor (GCP, Neon, Upstash, CloudAMQP, LiveKit, GCS, Grafana Cloud) en secretos de `GitHub Actions`.

### 3. Pipeline de CI roto

La rama principal debe estar en estado ejecutable en todo momento.

## Estado actual (noviembre 2026)

El CI (punto 1) se implementó con GitHub Actions como se describe. El CD quedó distinto a lo propuesto:

| Destino | Cómo se despliega | Desde |
|---|---|---|
| GCP Cloud Run (backend completo) | Triggers de Cloud Build por repo | `main` |
| Azure Container Apps (gateway, user, server, voice, payments) | `deploy-azure.yml` (GitHub Actions → ACR → Container App) | `chore/deploy-azure` |
| Web en Firebase Hosting | `firebase-deploy.yml` (GitHub Actions) | `main` de ui-frontend |
| Web en Vercel | `vercel-deploy.yml` | `chore/migracion-vercel` de ui-frontend |
| Backoffice en Netlify | `netlify-deploy.yml` | `main` de ui-backoffice |
| Backoffice en Vercel | `vercel-deploy.yml` | `chore/migracion-vercel` de ui-backoffice |

Los secretos de Azure viven en Key Vault y los de GCP en la configuración de cada servicio de Cloud Run. Ver [ADR-011](ADR-011_Migracion_Azure_y_Vercel.md).

## Cobertura

| Etapa | Trigger | Acción |
|---|---|---|
| CI lint+unit | Cada pull request | `Spotless`/`Ruff`, `JUnit5`/`Pytest`, gate 70% `JaCoCo` |
| CI integración+contrato | Cada pull request | `Testcontainers`, `Schemathesis` + `oasdiff`, smoke `/livez`/`/readyz` |
| CI SAST | Cada pull request | `Semgrep` |
| Merge | Fallas en tests/SAST/contrato | Bloqueado (sin push directo a `main`) |
| CD backend | Branch principal | `GitHub Actions` → `GCE` + `Docker Compose` |
| CD web | Branch principal | `Cloudflare Pages` automático |
| CD mobile | Manual | Compilación `APK` |

## Consecuencias

### Positivas

- La rama principal siempre está en estado ejecutable.
- El despliegue es reproducible y repetible desde el pipeline.
- El SAST aporta una capa de seguridad previa a producción.

### Negativas

- Requiere mantener una infraestructura de CI/CD estable.
- Un CI en rojo no atendido a tiempo se convierte en un bloqueante para todo el equipo.
- La automatización del CD exige configurar correctamente las credenciales y los entornos (secretos multi-proveedor en `GitHub Actions`).
- `Schemathesis` + servicios levantados suman tiempo al pipeline.

## Alternativas consideradas

### SAST - CodeQL
CodeQL es una alternativa válida para realizar análisis estático de seguridad, pero se descarta para este proyecto debido a que el repositorio es **privado**, lo que impide el uso de CodeQL en su modalidad gratuita. Se adopta **Semgrep**, que permite mantener una estrategia de SAST simple y homogénea para los distintos microservicios y lenguajes utilizados.