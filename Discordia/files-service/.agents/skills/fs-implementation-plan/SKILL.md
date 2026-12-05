---
name: fs-implementation-plan
description: Redactar o retomar planes de Files Service con fases por flujo, pruebas primero y tareas bloqueantes y no bloqueantes. Usar para cambios de gestión de archivos, integraciones de almacenamiento y trabajo asíncrono de FS.
---

# Plan de implementación de Files Service

1. Leer AGENTS, el contrato, el ADR y el plan vigente. Inspeccionar el caso de uso, sus puertos, persistencia, adaptadores, configuración y pruebas. Separar el comportamiento comprobado del diseño por implementar.
2. Escribir en `docs/plans/`. Dividir por flujo e indicar **Problema**, **Propuesta** y notas de aceptación. Numerar checkboxes **B** bloqueantes y **NB** no bloqueantes, con subítems para tareas retomables. Empezar por pruebas del comportamiento, continuar con el cambio mínimo y cerrar con refactors verificables.
3. Especificar tipos, errores, estados, límites transaccionales y rutas de código. Para GCS, identificar reserva, objeto y generación, precondiciones, carreras, estados inciertos y retención. Para AMQP y Pub/Sub, indicar identidad, ACK, reentrega, deduplicación, reintento, recuperación y trabajo en reposo.
4. Documentar las garantías y precondiciones de otros servicios fuera de los checkboxes de implementación de FS. Para migraciones, incluir orden de despliegue, compatibilidad y criterio para retirar columnas o contratos. Registrar decisiones abiertas con sus consecuencias.
5. Marcar una tarea solo con evidencia. Registrar los NB diferidos y su efecto. Revisar IDs, enlaces, alineación con contratos y alcance. Cuando se pide un plan, entregar documentación.
