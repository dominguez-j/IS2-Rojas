---
name: frontend-implementation-plan
description: Redactar o actualizar planes de implementación frontend con fases por flujo, checkboxes bloqueantes y no bloqueantes, diseño universal y criterios de prueba. Usar cuando se solicita planificar una feature frontend o retomar un plan existente.
---

# Plan de implementación frontend

1. Leer la guía del repo, el sistema de diseño, los componentes, hooks, rutas, adaptadores, tipos y tests existentes. Cuando el flujo depende de otro servicio, verificar el contrato y el código disponible antes de asignar comportamientos al cliente.
2. Guardar el plan en el lugar que use el repo para sus planes. Preparar primero el alcance, los límites del cliente y una lista o tabla de garantías externas verificadas o pendientes, sin convertir cambios de otros servicios en checkboxes del frontend.
3. Separar los flujos en fases y escribir **Problema**, **Propuesta** y las notas que se necesiten para retomar. Asignar identificadores estables a las tareas: `B · 2.1` para bloqueantes y `NB · 2.2` para no bloqueantes. Usar subítems si un cambio se puede verificar por partes.
4. Dentro de cada fase, definir primero los comportamientos observables y sus pruebas. Después detallar el cambio mínimo, los casos alternativos y los refactors sin cambio funcional. Descomponer tareas grandes hasta que se puedan retomar sin reconstruir decisiones. Mantener los refactors opcionales como NB cuando el comportamiento ya está cubierto.
5. Especificar dónde vive cada cambio y qué extiende: rutas, ViewModels, hooks, componentes, DTOs, contratos, adaptadores y pruebas. Indicar precondiciones, validaciones, estados en curso y fallidos, correlación, cancelación, reintentos y qué ve el usuario cuando una dependencia no cumple su contrato.
6. Detallar estados visuales y tokens reales del proyecto. Incluir foco, teclado, lector de pantalla, contraste, error, hover y alternativa táctil cuando correspondan. Describir web y nativo por separado solo donde difieran. Si hay incertidumbre de plataforma o SDK, documentar capacidades comprobadas y alternativas.
7. Marcar `[x]` solo con evidencia y registrar junto al ítem la prueba ejecutada y el resultado. Conservar los NB omitidos con el motivo y el efecto de postergarlos. Revisar consistencia de IDs y dependencias, y dejar una próxima tarea concreta. Cuando se pide únicamente un plan, el archivo del plan es el entregable.
