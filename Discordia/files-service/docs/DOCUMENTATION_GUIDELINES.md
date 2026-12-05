# Cómo documentar el proyecto

La documentación sirve a personas y agentes. Escribir de forma puntual, sencilla
y centrada en el propósito, las decisiones y el comportamiento verificable.

## Dónde va cada contenido

| Lugar | Contenido |
|---|---|
| `README.md`, `ARCHITECTURE.md` y `docs/` | Estado actual, propósito y decisiones tomadas, con explicaciones breves |
| `docs/plans/` | Planes de implementación, verificaciones por fase y decisiones abiertas asociadas |
| `docs/detailed/` | Configuración, estructura técnica y procedimientos detallados |
| `contracts/` | API asincrónica mínima: ejemplos, precondiciones, garantías y éxito/error; AsyncAPI sincronizada |
| `docs/adr/` | Decisiones arquitectónicas importantes ya acordadas y sus razones |
| `AGENTS.md` | Reglas esenciales para agentes y enlaces a los detalles |
| `docs/CHANGELOG.md` | Versión documental vigente e historial de cambios; única excepción a la pauta de estado actual |

## Solo estado actual

Todo documento describe lo que vive actualmente en el repositorio. No conservar
contratos retirados, diseños reemplazados, comparaciones con versiones anteriores,
relatos de refactors ni resultados de pruebas de implementaciones pasadas. Mantener
las razones y restricciones que siguen vigentes, expresadas en presente.
Los ADR documentan decisiones actuales y su fundamento, no una cronología.

No crear archivos, carpetas o secciones de documentación histórica sin instrucción
explícita del usuario sobre su estructura. La única excepción es `docs/CHANGELOG.md`,
que conserva el historial de cambios para cumplir su propósito. Eliminar documentos
exclusivamente legacy y actualizar sus enlaces; no conservarlos como referencias.
Las versiones vigentes de mensajes, migraciones aplicables y campos aún presentes
en el esquema sí se documentan: retirar historia documental no autoriza borrar
migraciones, datos de auditoría ni compatibilidad que exista en el código.
Los procedimientos de despliegue y recuperación deben seguir siendo precisos.

## Estado, diseño y elecciones abiertas

Distinguir lo implementado de lo decidido para implementar. No describir una
dependencia agregada como una capacidad que ya funciona. La documentación general
refleja el repositorio actual y puede enlazar una decisión abierta, sin convertirse
en una lista de pendientes ni presentar propuestas como acuerdos.

Para decisiones abiertas, identificar qué se necesita elegir, qué información
falta, qué alternativas existen y sus consecuencias. Antes de recomendar una,
consultar documentación, código e instrucciones para comprobar si ya fue tomada.
Si sigue abierta, presentar alternativas y recomendación al usuario y preguntarle
cómo continuar. No implementar una elección no acordada como si fuera un detalle
resuelto. Continuar con trabajo independiente que ya esté autorizado.

Al resolverse, trasladar la decisión y sus consecuencias a documentación general,
detallada o ADR, según corresponda, y actualizar los enlaces del plan. El plan
puede conservar las tareas de verificación, integración o despliegue de una
decisión tomada. La falta de pruebas no vuelve a abrir la decisión.

## Cuándo escribir un ADR

Un ADR explica una decisión que cambia responsabilidades, límites, consistencia
o garantías de seguridad del sistema y que necesita conservar su razonamiento.
Ejemplo: el flujo de carga, validación, descarga y eliminación de imágenes.

La elección entre LavinMQ, Pub/Sub y Eventarc se explica en documentación general
o técnica. Las elecciones abiertas se registran en el plan correspondiente. Las versiones de dependencias,
comandos y convenciones de carpetas tampoco necesitan un ADR propio.
Conservar la exigencia específica de justificar en un ADR cualquier llamada HTTP
de negocio entre microservicios que se aparte de la política async-first.

Un ADR incluye contexto, decisión acordada, razones y consecuencias. No usar un
ADR aceptado para guardar preguntas abiertas o un catálogo de tareas.

## Mantenimiento

La documentación debe ser autocontenida: explicar aquí responsabilidades, reglas,
contratos y razones necesarios para trabajar con acceso únicamente a FS. No exigir
lectura de ADR o documentación de otros repositorios de microservicios. Se puede
explicar el motivo de una decisión vigente, sin conservar la cronología de su adopción.
Usar “el servicio de perfiles” para esa integración, sin nombres de repositorios.
Documentar los mensajes y bindings necesarios; el consumidor administra sus colas
y DLQ. Conservar las colas propias de FS y los identificadores públicos del contrato.

Las referencias externas de arquitectura y contratos de Discordia se dirigirán
únicamente al repositorio de documentación general cuando esté disponible. Hoy no
se dispone de él: no inventar enlaces ni asumir acceso. Los enlaces internos de
FS y fuentes oficiales de proveedores para verificar herramientas o avisos de
seguridad siguen siendo válidos; no reemplazan la definición local del contrato.

Actualizar la documentación en el mismo cambio que altera el comportamiento.
Revisar que las afirmaciones coincidan con código y contratos, y comprobar enlaces.
Mantener detalles técnicos en `detailed`, evitando duplicarlos en cada resumen.
Al poblar una carpeta, retirar su `.gitkeep`, incluso si se agregan subcarpetas.
No incluir secretos, valores de entorno ni contenido de `.env`/`.env.*`.

## Versionado

Registrar la versión documental vigente y su historial únicamente en [CHANGELOG.md](CHANGELOG.md).
El README debe enlazarla; los documentos individuales no llevan versión documental.
Conservar las entradas de versiones pasadas únicamente en ese archivo.
Aplicar SemVer al preparar una versión: major para cambios incompatibles de
implementación, arquitectura o API; minor para capacidades y especificación
adicional; patch para correcciones y mantenimiento.

La versión identifica la documentación, no el binario ni el tipo de mensaje.
AsyncAPI conserva `asyncapi` (versión de especificación) e `info.version`
(versión del contrato), independientes de la versión documental.

Acumular modificaciones entre commits; cambiar versión solamente al preparar un
commit autorizado o cuando el usuario indique una versión específica. No incrementar
por consulta ni hacer commits para versionar sin autorización. Registrar cada cambio
con su versión y fecha de preparación en el changelog. No atribuir commits,
despliegues o publicaciones inexistentes. Mantener Markdown y AsyncAPI consistentes;
los ejemplos no contienen datos reales.
