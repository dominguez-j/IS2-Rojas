# AGENTS.md — Discordia Web

## Propósito

Este repositorio contiene el frontend web de **Discordia**, proyecto de Ingeniería de Software II.

Este archivo define reglas de trabajo para agentes de IA que modifiquen este repositorio. No reemplaza al `README.md`, los ADR ni la documentación de arquitectura. Ante un conflicto, respetar primero las decisiones documentadas específicamente para el frontend.

## Antes de modificar código

1. Leer `README.md`.
2. Inspeccionar la implementación y estructura actuales.
3. Revisar los ADR o documentación relacionada si existen.
4. Reutilizar componentes, rutas y patrones existentes antes de crear alternativas nuevas.
5. No modificar código ajeno a la tarea salvo que sea estrictamente necesario.
6. No introducir dependencias nuevas sin una necesidad concreta y justificada.

## Contexto de arquitectura

Discordia utiliza una arquitectura de microservicios y este repositorio representa el cliente web.

- El frontend consume contratos públicos de los servicios; no debe depender de detalles internos de sus bases de datos.
- No duplicar reglas de negocio críticas que deban resolverse en backend.
- No inventar endpoints o formatos de respuesta. Revisar el contrato de API existente antes de implementar una integración.
- Mantener separadas la presentación, el acceso a API y el estado/lógica de aplicación cuando la complejidad lo justifique.

## Stack del proyecto

Este template utiliza versiones fijadas de:

- React 19
- React DOM 19
- TypeScript 5
- React Router 8
- React Router Framework Mode
- Vite
- Tailwind CSS 4

El proyecto está configurado actualmente como SPA con:

```ts
ssr: false
```

No activar SSR ni cambiar el modo de React Router salvo que la tarea lo requiera explícitamente y el equipo haya acordado el cambio.

## React Router

Este repositorio ya contiene documentación para agentes en:

```text
.agents/skills/react-router/
```

Antes de modificar routing, route modules, loaders, actions, navegación o configuración de React Router:

1. Leer `.agents/skills/react-router/SKILL.md`.
2. Identificar el modo actual del proyecto.
3. Utilizar la referencia correspondiente.
4. Aplicar documentación compatible con la versión instalada de React Router.

Este template utiliza **Framework Mode**. No aplicar patrones de Data Mode o Declarative Mode como si fueran equivalentes.

Las rutas se configuran actualmente desde `app/routes.ts` y los módulos de ruta viven bajo `app/routes/`.

## React y TypeScript

- Utilizar TypeScript para el código de aplicación.
- Evitar `any` cuando pueda modelarse un tipo razonable.
- Mantener componentes pequeños y con responsabilidades claras.
- Extraer lógica reutilizable cuando realmente se repita o complique el componente.
- No agregar estado global para información que puede mantenerse local.
- No utilizar `useEffect` como solución por defecto para lógica que React Router o el propio flujo de React ya pueden resolver mejor.
- Mantener consistencia con los patrones existentes antes de introducir nuevas abstracciones.

## Acceso a API

Cuando se incorporen llamadas a los microservicios:

- centralizar el acceso HTTP cuando exista o se cree una capa destinada a ello;
- no dispersar URLs base por componentes;
- utilizar variables de entorno para configuración dependiente del entorno;
- tipar requests y responses relevantes;
- manejar estados de carga y error;
- no asumir campos que el backend no haya definido;
- no colocar secretos de backend en variables expuestas al navegador.

## UI y estilos

Tailwind CSS ya forma parte del proyecto.

- Reutilizar estilos y componentes existentes antes de duplicarlos.
- Mantener accesibilidad básica: labels, botones semánticos, navegación por teclado y atributos ARIA cuando sean necesarios.
- Evitar componentes excesivamente grandes.
- No agregar una segunda librería de estilos o componentes sin necesidad y sin una decisión explícita del equipo.

## Dependencias

Las dependencias de `package.json` están fijadas a versiones concretas.

- Mantener el criterio de versiones exactas utilizado por el template.
- No cambiar versiones de React, React Router, Vite, TypeScript o Tailwind como efecto secundario de otra tarea.
- No introducir `^` o `~` sin una decisión consciente del equipo.
- No reemplazar `package-lock.json` por otro lockfile salvo que se migre explícitamente el gestor de paquetes.

## Testing y calidad

Actualmente `package.json` define estos scripts:

```bash
npm run dev
npm run build
npm run start
npm run typecheck
```

No asumir que existen `npm run test` o `npm run lint` mientras no estén definidos en `package.json`.

Si una tarea incorpora una estrategia de testing o linting nueva, debe hacerse explícitamente y de forma consistente para todo el proyecto, no agregando herramientas de manera incidental.

## Comandos del repositorio

Durante desarrollo:

```bash
npm install
npm run dev
```

Antes de finalizar cambios relevantes:

```bash
npm run typecheck
npm run build
```

No modificar código generado dentro de `build/` o dependencias dentro de `node_modules/`.

## Git y alcance de los cambios

- Mantener cambios pequeños y relacionados con la tarea.
- No realizar refactors masivos sin necesidad.
- No reescribir componentes completos si alcanza con una modificación localizada.
- No borrar documentación o configuración que no esté relacionada con el cambio.
- No realizar una migración de arquitectura frontend como efecto secundario de una funcionalidad pequeña.

## Antes de finalizar una tarea

1. Ejecutar `npm run typecheck`.
2. Ejecutar `npm run build` cuando el cambio pueda afectar compilación, routing o bundling.
3. Revisar errores y warnings introducidos por el cambio.
4. Verificar que no se hayan agregado secretos ni configuración privada al cliente.
5. Confirmar que el cambio respete los contratos de backend existentes.
6. Resumir brevemente qué se modificó y cualquier supuesto relevante.
