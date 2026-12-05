# ADR-010 — Estrategia de Testing

**Estado:** Propuesto

**Proyecto:** Discordia

## Contexto

Discordia es un sistema de microservicios que debe garantizar calidad, detectar regresiones automáticamente y validar el correcto funcionamiento de la comunicación entre servicios.

Se requiere cubrir:
- Lógica de negocio individual de cada microservicio.
- Interacciones entre servicios y con dependencias externas.
- Contratos de API entre servicios.
- Conexiones WebSocket en tiempo real.
- Tolerancia a fallos distribuidos.
- Comportamiento bajo carga y estrés.

## Decisión

### 1. Unit Tests

Cada microservicio tendrá sus propios tests unitarios.

Se probará la lógica de negocio de forma aislada, contemplando casos exitosos y de error.

**Stack:** Java 21 / Spring Boot 4 con `JUnit5 + Mockito` (gestión con `Maven`, cobertura con `JaCoCo`, formato con `Spotless`); Python 3.14 / FastAPI con `Pytest` (gestión con `UV`, lint con `Ruff`). Comandos unificados vía `Makefile` y `pre-commit`.

Se buscará alcanzar una **cobertura mínima del 70%** por servicio (gate de `JaCoCo` / cobertura de `Pytest`).

**Ejecución:** En cada PR.

### 2. Integration Tests

Se realizarán pruebas de integración entre servicios, con dependencias reales aisladas mediante `Testcontainers` en CI.

Se probará la interacción con las dependencias definidas en Arquitectura/Deploy: `PostgreSQL (Neon)` — una base lógica por servicio —, `Redis (Upstash)` y `RabbitMQ (CloudAMQP)`.

Se respetan las reglas de persistencia y propiedad de datos (ADR-001/ADR-002): cada dato tiene un único propietario, sin joins ni FKs entre servicios, referencias transversales por `UUID`, y consistencia eventual vía APIs o eventos asíncronos.

**Ejecución:** En CI.

### 3. API Contract Tests

Los contratos de API HTTP REST se definen en **OpenAPI 3.1** como única fuente de verdad (ver `adr/ADR-005_Contratos_API.md`).

Estrategia adoptada (schema-driven, código documentado con extracción en CI):
- **Java / Spring Boot:** autogeneración con `springdoc-openapi` desde controladores, DTOs y anotaciones.
- **Python / FastAPI:** generación nativa vía modelos `Pydantic`.
- **Extracción automatizada:** en CI cada servicio exporta su especificación (`openapi.json` / `openapi.yaml`) para versionarla y validarla.

Se verificarán automáticamente los contratos entre servicios para detectar cambios incompatibles en:
- Requests
- Responses
- Códigos HTTP 
- Estructuras de datos y JSON Schema
- Headers y `Content-Type`

**Herramienta principal: `Schemathesis`**, falla si la implementación diverge del contrato.


**Ejecución:** En CI, ante cada PR. El pipeline en rojo **bloquea el merge**.

### 4. WebSocket Tests

Toda conexión realtime de clientes (`HTTPS`/`WSS`) ingresa por el **API Gateway** (Java / Spring Boot), que valida `JWT` y aplica rate limiting. La voz/video va por **LiveKit Cloud (WebRTC)** y queda fuera del alcance de estos tests.

Se probarán los diferentes escenarios de conexión:
- Conexión exitosa.
- Usuario sin permisos (RBAC / JWT inválido).
- Canal inexistente.
- Desconexión y reconexión.

Se probará la entrega de mensajes a múltiples clientes (pub/sub entre instancias vía `RabbitMQ / CloudAMQP`) y los casos de mensajes perdidos o duplicados.

### 5. Testing de Fallos Distribuidos

Alineado a Arquitectura (sync solo con respuesta inmediata, resto eventos async en `RabbitMQ`) y a las convenciones de contrato (`Idempotency-Key`, consumidores idempotentes).

Se probarán:
- Fallos transitorios (retry con backoff + Circuit Breaker) y permanentes (compensar/notificar, sin silenciar errores) en la comunicación entre servicios.
- Operaciones que puedan producir efectos duplicados (ej. pagos/boosts/mensajes: verificar `Idempotency-Key` y deduplicación).
- Procesamiento de mensajes duplicados o fuera de orden en consumidores de eventos.

### 6. Load and Stress Testing

Se ejecutarán escenarios de carga y estrés con usuarios concurrentes contra el entorno productivo-like (`GCE` always-on, sin cold starts ni timeouts agresivos de WebSocket).

Se evaluarán:
- Endpoints críticos.
- Entrega de mensajes en tiempo real.

Se documentarán los resultados, cuellos de botella identificados y acciones tomadas.

**Herramientas candidatas:** k6, Artillery.

**Ejecución:** Manual.

### 7. Mutation Testing 

Se ejecutará un análisis de mutación sobre al menos un servicio core para medir la calidad real de la suite de tests.

Se espera:
- Reportar el **mutation score** obtenido.

**Herramientas candidatas:**
- Python: `mutmut`
- Java: `PIT`

No se va a integrar al pipeline de CI en cada push dado su costo de tiempo de ejecución. Alcanza con correrlo puntualmente y documentar el resultado.

## Cobertura

**Mínimo:** 70% de cobertura por servicio.

| Tipo de test | Cuándo se ejecuta |
|---|---|
| Unit Tests (`JUnit5`/`Pytest`, gate 70% `JaCoCo`) | En cada PR |
| Integration Tests (`Testcontainers` + Neon/Upstash/CloudAMQP) | En CI |
| API Contract Tests (`Schemathesis` + `oasdiff`, ver ADR-005_Contratos_API) | En CI (bloquea merge) |
| WebSocket / Fallos distribuidos | En CI |
| Load/Stress Tests | Periódicamente / Manual |

## Consecuencias

### Positivas

- Cada servicio valida su lógica de forma independiente.
- Los contratos de API se verifican automáticamente, evitando breaking changes no detectados.
- Se valida la tolerancia a fallos propios de arquitecturas distribuidas.
- La estrategia es escalable a medida que se agregan nuevos servicios.

### Negativas

- Mantener tests de integración y contract tests entre múltiples servicios requiere coordinación.
- Los tests de fallos distribuidos y load testing son complejos de implementar y configurar.
- Mutation testing tiene un costo alto de ejecución, por lo que se mantiene como opcional y no integrado al CI.

## Alternativas consideradas

