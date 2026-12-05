# ADR 0004: LavinMQ administrado por CloudAMQP

- Estado: propuesto.
- Fecha: 2026-10-02

## Contexto y decisión

CloudAMQP es el proveedor administrado; la instancia elegida ejecuta **LavinMQ**.
Se mantiene `faststream[cli,rabbit]`: el adaptador `RabbitBroker` de FastStream usa `aio-pika`
para conectarse por AMQP/AMQPS y no requiere instalar un cliente específico de LavinMQ.
El nombre de la variable `RABBITMQ_URL` y los nombres de las clases de FastStream son heredados;
no identifican el motor desplegado. Se conserva la variable por compatibilidad hasta acordar
un cambio de configuración.

## Argumentos de la topología actual

La implementación vigente en `src/app/adapter/inbound/messaging/topology.py` fue diseñada para
RabbitMQ. Por decisión del proyecto, se conservan sus argumentos mientras LavinMQ acepte las
declaraciones; no se les atribuyen garantías que LavinMQ no documente:

| Argumento actual | Dónde aparece | Evaluación para LavinMQ |
|---|---|---|
| `x-queue-type: quorum` | Cola principal y retries | Es el tipo de cola replicada de RabbitMQ. LavinMQ documenta colas estándar, de prioridad y streams, pero no quorum. Que el argumento aparezca en su panel no prueba replicación ni garantías quorum. Se conserva por compatibilidad futura, sujeto a prueba de declaración en LavinMQ. |
| `x-dead-letter-strategy: at-least-once` | Colas de retry | Es una modalidad documentada para colas quorum de RabbitMQ. No hay base para prometerla en LavinMQ; se conserva sin atribuirle esa garantía y se verifica el retorno real por TTL/DLX. |
| `x-overflow: reject-publish` | Colas de retry | LavinMQ sí lo documenta. No es incorrecto por sí solo, pero se incluyó como requisito de la modalidad anterior; decidir si se conserva según la política de capacidad, no como garantía de dead-lettering `at-least-once`. |
| `x-delivery-limit: 5` | Cola principal | LavinMQ sí lo documenta. Sin DLX en la cola principal, los mensajes que agoten ese límite se descartan según la política temporal de [ADR 0005](0005-discard-terminal-email.md). |
| `x-message-ttl`, `x-dead-letter-exchange`, `x-dead-letter-routing-key` | Colas de retry | LavinMQ los documenta. Pueden mantener los reintentos demorados, sujetos a prueba de integración con el broker real; no equivalen a la garantía específica de RabbitMQ quorum. |

La cola desplegada `notifications.email.send.v1` está vacía según la inspección del operador y
muestra `x-delivery-limit: 5` y `x-queue-type: quorum`.

## Referencias

- [FastStream sobre aio-pika](https://faststream.ag2.ai/latest/rabbit/)
- [Tipos, argumentos y redeclaración de colas en LavinMQ](https://lavinmq.com/documentation/amqp-queues)
- [Clustering de LavinMQ](https://lavinmq.com/documentation/clustering)
- [Quorum queues de RabbitMQ](https://www.rabbitmq.com/docs/quorum-queues)
- [Planes de CloudAMQP](https://www.cloudamqp.com/plans.html)
