---
name: messaging-api-implementation-plan
description: Redactar o retomar planes de implementación de API y flujos asíncronos de Messaging Service con fases, pruebas, contratos y tareas bloqueantes o no bloqueantes.
---

# Plan de implementación de Messaging Service

1. Leer AGENTS, README, ADR y contratos vigentes. Inspeccionar los casos de uso, DTOs, modelos, repositorios, migraciones, composición y pruebas antes de proponer cambios. Distinguir lo verificado en el código de las decisiones y precondiciones pendientes.
2. Separar los flujos en fases con **Problema**, **Propuesta** y notas. Usar checkboxes numerados con **B** para bloqueantes y **NB** para no bloqueantes. Dividir una tarea en subítems numerados cuando sus partes puedan verificarse o retomarse por separado.
3. Escribir primero las expectativas observables y las pruebas. Después detallar reglas, errores, DTOs y compatibilidad, transacciones, persistencia, migración, rutas de código y composición en main.py. Agregar refactors opcionales cuando reduzcan una duplicación comprobable.
4. Para eventos, indicar identidad, quién publica, audiencia, rutas, autorización, ACK, idempotencia, orden, duplicados, fallos parciales y recuperación. Distinguir la fuente de verdad de las copias locales y del aviso en vivo. Especificar qué se consulta en reposo, con qué frecuencia y cómo se acota el trabajo.
5. Documentar las garantías de otros servicios como precondiciones o decisiones a acordar, fuera de los checkboxes implementables en MS. Incluir compatibilidad de despliegue, configuración y observabilidad cuando afecten la entrega.
6. Marcar un checkbox solo con evidencia. Anotar los NB pendientes y por qué pueden diferirse. Revisar IDs, dependencias y enlaces. Si se pide solo un plan, entregar documentación.
