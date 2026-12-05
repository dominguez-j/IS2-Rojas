# ADR 0001: FastStream como adaptador de RabbitMQ

- Estado: aceptada
- Fecha: 2026-09-26

Nota posterior: [ADR 0004](0004-lavinmq-cloudamqp.md) fija LavinMQ como broker desplegado.
Se conserva la integración `rabbit` de FastStream por compatibilidad AMQP 0-9-1; las menciones
históricas a RabbitMQ en este ADR no describen el motor actual.

## Contexto

El servicio necesita consumir comandos desde RabbitMQ de forma asíncrona. El equipo busca evitar
la implementación manual de lifecycle, serialización, acknowledgements, inyección de
dependencias, documentación AsyncAPI y utilidades de testing.

FastStream ofrece integración RabbitMQ sobre `aio-pika`, mantiene acceso a las primitivas
nativas y dispone de una API orientada a handlers async. El proyecto continúa antes de la
versión 1.0, por lo que una versión menor puede introducir incompatibilidades.

## Decisión

Utilizar FastStream con el extra RabbitMQ y fijar la dependencia dentro de una versión menor
compatible. FastStream solo estará presente en:

- El adaptador de entrada de mensajería.
- Configuración y lifecycle.
- Probes y documentación AsyncAPI.
- Tests específicos del adaptador.

El dominio y la aplicación dependerán de puertos propios. La política de retry e idempotencia no
dependerá de mecanismos implícitos del framework.

## Consecuencias

Positivas:

- Menos código repetitivo de infraestructura.
- Handlers y validación completamente async.
- Documentación y tests de contratos con menor esfuerzo.
- Escape hatch hacia canales y conexiones nativas de `aio-pika`.

Negativas y mitigaciones:

- API pre-1.0: se fija una minor y se revisan changelogs antes de actualizar.
- Soporte comunitario sin SLA: se mantiene la frontera hexagonal y tests reales de RabbitMQ.
- Tests en memoria incompletos: se complementan con integración contra un broker real.

## Alternativas consideradas

- `aio-pika`: plan de reemplazo preferido, pero requiere más infraestructura manual.
- Taskiq: apropiado para task queues, menos adecuado para contratos de integración
  independientes del lenguaje.
- Celery: maduro, pero no se alinea tan bien con una aplicación async-first y agrega conceptos no
  necesarios.
