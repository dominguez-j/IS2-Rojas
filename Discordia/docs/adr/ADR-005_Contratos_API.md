# ADR-005 — Estrategia y Gobernanza de Contratos de API

**Estado:** Propuesto

**Proyecto:** Discordia

## Contexto

Discordia es un sistema distribuido compuesto por múltiples microservicios backend con un stack heterogéneo:
- Servicios en **Java 21 / Spring Boot** (API Gateway y microservicios de dominio).
- Servicio de mensajería en **Python / FastAPI**.
- Clientes que interactúan mediante HTTP REST a través del API Gateway.

Para garantizar la interoperabilidad, evitar regresiones en la integración y permitir el desarrollo en paralelo, la cátedra requiere que los **contratos de API entre servicios estén definidos con OpenAPI/Swagger como fuente de verdad**, valorando positivamente la **verificación automatizada de estos contratos**.

Este ADR define cómo se crean, versionan y verifican automáticamente los contratos de API del sistema.

## Decisión

### 1. OpenAPI 3.1 como Fuente de Verdad

Todas las APIs HTTP REST expuestas y consumidas entre servicios se especifican formalmente bajo el estándar **OpenAPI 3.1**.

- La especificación OpenAPI constituye el contrato formal y la única fuente de verdad técnica para las rutas, métodos HTTP, parámetros, estructuras de payload (JSON Schema) y respuestas (códigos de estado y esquemas).
- Actúa como base para la documentación viva (Swagger UI), generación de clientes tipados y suites de prueba automatizadas.

### 2. Estrategia de Definición: Código Documentado con Extracción en CI

Para cumplir con la recomendación de contratos preferentemente autogenerados y evitar la desincronización (*drift*) entre especificación y código:

- **En Java / Spring Boot:** Se utiliza `springdoc-openapi`, autogenerando el contrato OpenAPI a partir de los controladores, DTOs y anotaciones de esquema.
- **En Python / FastAPI:** Se aprovecha la generación nativa de OpenAPI integrada en el framework, basada en modelos de validación de **Pydantic**.
- **Extracción automatizada:** Durante el pipeline de CI, cada servicio exporta su especificación OpenAPI actualizada (`openapi.json` / `openapi.yaml`) para ser versionada y validada contra los consumidores.

### 3. Verificación Automatizada de Contratos con Schemathesis

Se adopta **Schemathesis** como la herramienta principal para la verificación automatizada de contratos de API, integrada en el pipeline de Integración Continua (CI):

- **Pruebas basadas en propiedades (Property-based testing):** Schemathesis toma la especificación OpenAPI como fuente de verdad y genera automáticamente cientos de casos de prueba (requests con valores válidos, límites y malformados) contra los servicios en ejecución.
- **Validación de conformidad:** Verifica que:
  - Ningún endpoint devuelva códigos HTTP no documentados en la especificación.
  - Las estructuras y tipos de datos en las respuestas respeten estrictamente los esquemas JSON declarados.
  - Los encabezados y tipos de contenido (*Content-Type*) coincidan con el contrato.
- Si un cambio en el código produce una respuesta que viola el contrato OpenAPI, el pipeline de CI falla automáticamente y bloquea el merge.

### 4. Gobernanza y Prevención de Breaking Changes

Para asegurar la evolución compatible de las APIs a lo largo de los checkpoints:

- **Detección de incompatibilidades en CI:** Se integra una verificación semántica (mediante herramientas de diff como `oasdiff` o comprobación de esquemas) que compara el contrato de la rama de trabajo contra el de la rama principal.
- **Reglas de retrocompatibilidad:** Se prohíbe en endpoints existentes:
  - Eliminar campos en respuestas que los consumidores esperan.
  - Agregar campos obligatorios en el body de requests existentes.
  - Renombrar rutas o modificar tipos de datos ya establecidos.
- Todo cambio no compatible debe introducirse mediante versionado explícito en la ruta (ej. `/v1/` a `/v2/`).

### 5. Convenciones Básicas del Contrato de API

Para mantener coherencia entre las APIs desarrolladas en Java y en Python:

- **Formato estándar de errores (RFC 9457 - Problem Details):** Todas las respuestas de error (4xx y 5xx) devuelven una estructura predecible con `type`, `title`, `status`, `detail` e `instance`.
- **Unificación de errores de validación (HTTP 422):** Se adopta `422 Unprocessable Entity` para errores de validación de esquema tanto en FastAPI como en Spring Boot (mediante `@ExceptionHandler`), evitando discrepancias de códigos de estado entre servicios.
- **Timestamps:** Formato **RFC 3339 / ISO 8601** en UTC (`YYYY-MM-DDTHH:mm:ss.sssZ`).
- **Idempotencia:** Soporte del header `Idempotency-Key` en operaciones críticas (ej. pagos, acciones no repetibles) para que el contrato garantice la deduplicación de solicitudes.
- **Paginación:** Estandarización de parámetros de paginación (`cursor` o `page`/`limit`) en endpoints que retornen colecciones.

## Consecuencias

### Positivas
- **Alineación con la pauta de cátedra:** OpenAPI funciona como contrato estandarizado y Schemathesis automatiza su verificación sin requerir escribir tests manuales de contrato para cada campo.
- **Detección temprana de regresiones:** Los cambios incompatibles entre servicios se detectan en CI antes del despliegue en la nube.
- **Desarrollo desacoplado:** Cualquier servicio o cliente puede consultar la especificación OpenAPI o montar mocks para avanzar de forma independiente.
- **Cero drift:** Al generarse a partir de código validado (Springdoc y Pydantic), el contrato siempre refleja la implementación real del servicio.

### Negativas
- **Tiempo de ejecución en CI:** La ejecución de Schemathesis requiere que los servicios estén levantados en el entorno de pruebas, sumando tiempo al pipeline.
- **Rigor en los modelos de datos:** Exige a los desarrolladores definir tipos, validaciones y descripciones completas en sus DTOs y modelos para que los contratos sean precisos.

## Alternativas consideradas

### Dredd
**Descartada.**  
Es una de las herramientas históricamente recomendadas para verificación de OpenAPI. Sin embargo, el proyecto Dredd se encuentra **archivado y sin mantenimiento activo** desde finales de 2024, y cuenta con soporte limitado para OpenAPI 3.1. Se adopta **Schemathesis**, que cuenta con soporte activo y capacidad de property-based testing.

### Pact (Consumer-Driven Contract Testing)
**Descartada frente a Schemathesis para este alcance.**  
Pact es un estándar industrial potente para pruebas de contrato basadas en el consumidor. No obstante, requiere que cada consumidor defina y mantenga archivos de pacto específicos y añade la sobrecarga de operar un servidor de almacenamiento (*Pact Broker*). Schemathesis permite verificar el cumplimiento del contrato directamente sobre la especificación OpenAPI ya existente sin infraestructura adicional.

### Spec-First Estricto (Edición manual de YAMLs)
**Descartada.**  
Escribir manualmente los archivos OpenAPI en YAML previo a la programación suele generar desincronización frecuente cuando el código cambia durante el desarrollo iterativo. Se opta por código documentado con extracción automática y validación en CI.
