---
name: gateway-implementation-plan
description: Redactar o retomar planes de implementación de API Gateway para cambios de rutas, autenticación, autorización, filtros e integraciones entre servicios.
---

# Planes de implementación de API Gateway

1. Leer `AGENTS.md`, [README](../../../README.md), [rutas](../../../docs/GATEWAY.md) y los contratos, ADR y pruebas afectados. Identificar el caller, la ruta, el destino y la configuración efectiva. Distinguir el código existente del diseño propuesto.
2. Escribir el plan en `docs/plans/`. Dividirlo por flujo y describir **Problema**, **Propuesta** y **Criterio de aceptación** para cada fase. Usar checkboxes numerados **B** para tareas bloqueantes y **NB** para no bloqueantes. Formular primero los casos observables, después los cambios mínimos y al final los refactors acotados. Dividir tareas que no puedan verificarse por separado.
3. Especificar archivos, tipos, métodos, rutas y configuración. Para cada integración indicar métodos HTTP, transformaciones de path, headers que se conservan o reemplazan, identidad de cada parte, autorización, códigos de error y límites de timeout o caché. Si hay variantes de plataforma, separar el contrato del mecanismo que lo implementa y ubicar la selección en el arranque.
4. Documentar garantías del servicio destino y requisitos de infraestructura fuera de los checkboxes de código de Gateway. Cuando cambie el despliegue, definir precondiciones, modo compatible, comprobaciones de aceptación y reversión. Incluir las decisiones pendientes con su impacto.
5. Marcar tareas solo con evidencia. Registrar los NB diferidos y cualquier requisito operativo descubierto. Verificar consistencia con el contrato, enlaces y numeración. Si el pedido es solo un plan, entregar documentación.
