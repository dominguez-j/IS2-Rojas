# ADR-008 — Stack Tecnológico

**Estado:** Aprobado

**Proyecto:** Discordia

## Contexto

Se busca decidir un estándar de herramientas de desarrollo entre todos los integrantes.

Desde frameworks estables, herramientas para mejorar la cálidad del código y lenguajes con los que se sientan cómodos.

## Decisión

Se decidió el siguiente stack tecnológico:

### 1. Backend

* **Java 21 LTS con Spring Boot 4**.
    * Gestión de dependencias: **Maven**.
    * Linter: **Spotless**.
    * Cobertura: **JaCoCo**.
    * Tests: **JUnit5, Mockito y Testcontainers**.
* **Python 3.14 con FastAPI 0.141**.
    * Gestión de dependencias: **UV**.
    * Linter: **Ruff**.
    * Tests: **Pytest**.

### 2. Frontend Web

* **Typescript 5**.
* **React + React Router**.

### 3. Frontend Mobile

* **React Native**.

### 4. Prototipado

* **Figma**.

### 5. Gestión del proyecto

* **Jira**.

### 6. Utilidades para desarrollo local

* **Make**.
* **pre-commit**.

## Estado actual (noviembre 2026)

- **Frontend web y mobile:** se reemplazaron React + React Router (web) y React Native CLI (mobile) por una sola app universal con **Expo SDK, Expo Router y React Native Web**, en TypeScript, organizada como monorepo con npm workspaces.
- **Python:** además de messaging, también notifications-service y payments-service usan Python / FastAPI con UV, Ruff y Pytest.

## Consecuencias

### Positivas
- Usar `Makefile` facilita la ejecución de los comandos y el formato es idéntico independientemente del lenguaje del repositorio.
- El uso de `linters` y `pre-commit` nos garantiza que no haya discrepancias en el formato el que se codea.
- Algunos de los integrantes ya trabajaron con `Java`.
- `Python` es un lenguaje amigable de aprender.
- Se eligió `React` por recomendación de la cátedra/corrector.

### Negativas
- Hay algunas de las tecnologías como `React` y `Figma` con las que el equipo no está familiarizado.
- No se van a usar todas las herramientas que provee `Jira`.

## Alternativas consideradas