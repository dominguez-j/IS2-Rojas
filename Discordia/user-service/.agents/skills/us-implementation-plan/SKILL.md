---
name: us-implementation-plan
description: Redactar o retomar planes de User Service con fases por flujo, pruebas primero y tareas bloqueantes y no bloqueantes. Usar para cambios de dominio, API, persistencia o integraciones de US.
---

# Plan de implementación de User Service

1. Leer AGENTS, README, arquitectura y los ADR y contratos del flujo. Revisar el comportamiento en los puntos de entrada, DTO, modelos, puertos, adaptadores, configuración, persistencia y pruebas. Distinguir lo que existe de la solución prevista.
2. Guardar el plan en `docs/plans/`. Dividirlo por flujo. Incluir en cada fase **Problema**, **Propuesta** y **Aceptación**, seguidos de checkboxes con ID estable, prefijo **B** para bloqueantes y **NB** para no bloqueantes. Subdividir tareas que no puedan retomarse a partir de su propio enunciado.
3. Definir primero resultados verificables y pruebas de errores, concurrencia y compatibilidad según corresponda. En los checkboxes siguientes especificar el cambio mínimo, su división por capas y los refactors no funcionales separables. Dar nombres orientativos, rutas de código, DTO, validaciones, estados, contratos y límites transaccionales concretos.
4. Para integraciones, precisar identidad, permisos, audiencia, tiempos, errores y política de reintento. Para persistencia y mensajería, incluir idempotencia, orden, commits, fallos parciales y datos existentes que afecten el flujo. Documentar contratos, garantías y precondiciones de otros servicios fuera de los checkboxes de implementación de US.
5. En migraciones, describir convivencia, orden de activación, criterios de corte y reversión. Registrar decisiones abiertas con opciones y consecuencias. Incluir detalles operativos que condicionen las pruebas o la puesta en producción. El alcance es backend.
6. Marcar tareas con evidencia y dejar constancia de los NB diferidos y su impacto. Revisar IDs, enlaces, cobertura y alcance. Cuando se pide un plan, entregar la documentación.
