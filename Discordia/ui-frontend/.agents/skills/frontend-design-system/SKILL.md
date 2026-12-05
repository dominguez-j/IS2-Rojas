---
name: frontend-design-system
description: Usar al crear o modificar interfaces, layouts, formularios, controles, modales o interacciones visuales en este repositorio. Consultar primero el catálogo y la implementación existente, respetar el sistema visual y decidir si una pieza debe ser genérica o específica de una feature.
---

# Diseño frontend y sistema de diseño

Seguí este skill antes de implementar cambios visuales en Discordia.

## Antes de implementar

1. Consultá `docs/design-system-components.md` para encontrar componentes,
   patrones, tokens y recursos visuales existentes que puedan resolver la
   necesidad.
2. Después, verificá el código fuente, los exports de
   `packages/design-system/src/index.ts`, los usos actuales y los tests
   cercanos. El catálogo sirve como índice práctico; la implementación y sus
   tipos son la fuente de verdad si hay diferencias.
3. Inspeccioná el componente afectado, su layout padre y todas las superficies
   relacionadas antes de editar.
4. Revisá `packages/design-system/src/tokens.ts` y reutilizá colores,
   espaciados, radios, tipografía y convenciones de objetivos táctiles. Evitá
   introducir valores hardcodeados equivalentes sin una razón concreta.
5. Identificá comportamientos que deban mantenerse consistentes en layouts
   compactos/móviles y de escritorio, formularios relacionados y controles
   repetidos.

## Decidir dónde debe vivir la pieza

- Creá un componente genérico en `design-system` cuando su apariencia y
  comportamiento sean estables, transversales y reutilizables en distintas
  features.
- Mantené la pieza dentro de la feature cuando dependa de datos, reglas de
  negocio o interacciones propias del dominio.
- No conviertas algo en genérico solo porque se use en dos lugares: la
  abstracción debe reducir duplicación significativa sin sumar configuración
  innecesaria.
- Si un componente existente está cerca de resolverlo, extendelo con props
  tipadas y valores por defecto razonables para conservar el comportamiento de
  quienes ya lo usan.
- Buscá helpers, iconos, hooks e implementaciones por plataforma antes de
  añadir dependencias o abstracciones paralelas.
- Si agregás, quitás o cambiás exports públicos, actualizá
  `docs/design-system-components.md`.

## Respetar el diseño existente

- Seguí la identidad visual de Discordia: superficies oscuras, colores
  semánticos existentes, bordes consistentes, acentos moderados, espaciado,
  tipografía y estados de interacción.
- En perfiles, usa el color semántico de presencia (`success`, `warning`,
  `pending` o `danger` para No molestar) como anillo del avatar, manteniéndolo
  alineado con el indicador de actividad. Reserva el blanco para estados
  seleccionados explícitos.
- Preferí componentes de `@discordia/design-system` e iconos mediante `Icon` e
  `IconsMap` (web: Iconify; Android/iOS: MaterialIcons, ver
  `docs/platform-resolution.md`). Un icono nuevo se registra en `iconsMap` y
  `nativeIconsMap`, con la misma llave en los dos. Para controles de interfaz,
  evitá glifos emoji o implementaciones SVG/iconográficas aisladas, y no uses
  `@iconify/react` fuera de `Icon.tsx`: React Native no puede dibujar su
  `<svg>`.
- Hacé que los controles sean accesibles por teclado y lectores de pantalla:
  etiquetas y roles significativos, estados seleccionado/deshabilitado y
  feedback visible de foco o presión.
- Conservá el comportamiento en web, Android e iOS. Usá primitivas de React
  Native y los patrones de resolución por plataforma existentes; no agregues
  comportamiento exclusivo de web sin una alternativa segura para native.
- Adaptá los layouts a anchos pequeños y viewports bajos. Revisá truncado y
  ajuste de texto, desplazamiento, posición de popovers, áreas táctiles y
  stacking/z-index.
- Reutilizá patrones existentes de animación y overlays en vez de introducir
  transiciones distintas sin necesidad.

## Antes de finalizar

- Revisá el diff completo para detectar inconsistencias visuales, lógica
  duplicada y cambios fuera de alcance.
- Si el cambio dejó una pieza sin consumidores (componente, export o helper),
  borrala en el mismo cambio y sacala de `docs/design-system-components.md`;
  lo único que puede quedar sin usar es un repository HTTP pendiente de un
  endpoint, y con su `TODO`.
- Verificá el typecheck, lint, tests o escenario manual más acotado que cubra el
  cambio, salvo que el usuario haya pedido no ejecutar verificaciones.
- Comunicá con claridad cualquier limitación restante, especialmente si un
  control es solo visual o todavía no está conectado a comportamiento real.
