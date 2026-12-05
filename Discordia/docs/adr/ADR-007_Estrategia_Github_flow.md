# ADR-007 — Uso de GitHub Flow

**Estado:** Aprobado

**Proyecto:** Discordia

## Contexto

Necesitamos definir una estrategia de trabajo con Git y GitHub que permita que varios integrantes del equipo puedan desarrollar funcionalidades en paralelo sin modificar directamente la rama principal del proyecto.

Además, buscamos que los cambios puedan ser revisados antes de incorporarse a `main`.

## Decisión

Decidimos utilizar **GitHub Flow** como estrategia de trabajo con los repositorios.

Cada cambio o funcionalidad se desarrollará en una rama separada creada a partir de `main`. Una vez finalizado el trabajo, la rama se subirá al repositorio remoto y se creará un **Pull Request** para revisar los cambios antes de realizar el merge a `main`.

## Justificación

1. **Trabajo en paralelo:** Cada integrante puede desarrollar cambios en su propia rama sin interferir con el trabajo de los demás.

2. **Protección de `main`:** Los cambios no se incorporan directamente a la rama principal, reduciendo el riesgo de introducir errores.

3. **Revisión de código:** Los Pull Requests permiten revisar y discutir los cambios antes de integrarlos.

4. **Simplicidad:** GitHub Flow utiliza pocas ramas y un flujo sencillo, adecuado para un proyecto en el que los cambios se integran frecuentemente.

## Consecuencias

* Cada nueva funcionalidad o cambio deberá realizarse en una rama independiente.
* Los cambios deberán subirse a GitHub y pasar por un Pull Request antes de incorporarse a `main`.
* Los integrantes del equipo deberán mantener sus ramas actualizadas para reducir posibles conflictos durante el merge.

## Excepción vigente: ramas base de la migración

Durante la migración a Azure y Vercel ([ADR-011](ADR-011_Migracion_Azure_y_Vercel.md)), algunos repos trabajan sobre una rama base de larga duración en lugar de `main`:

- `chore/deploy-azure`: api-gateway, user-service, server-service, voice-service y payments-service;
- `chore/migracion-vercel`: ui-frontend y ui-backoffice.

En esos repos, las ramas de trabajo salen de la rama `chore` y los PRs apuntan a ella. `main` sigue protegida y despliega el entorno de respaldo en GCP. Cuando termine la migración, la rama `chore` se integra a `main` y se vuelve a GitHub Flow puro.

## Alternativas consideradas
