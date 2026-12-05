# ADR 0002: Entrega al menos una vez e idempotencia persistente

- Estado: aceptada
- Fecha: 2026-09-26

Nota posterior: [ADR 0004](0004-lavinmq-cloudamqp.md) establece LavinMQ como broker objetivo.
La decisión de idempotencia y ack manual se mantiene; las garantías de dead-lettering específicas
de RabbitMQ quorum requieren revisión en LavinMQ.
La [ADR 0005](0005-discard-terminal-email.md) reemplaza la decisión de usar DLQ para
`email.send.v1`; los reintentos mediante TTL/DLX se mantienen.

## Contexto

RabbitMQ puede redeliver mensajes cuando un consumidor pierde la conexión antes del ack. Un
proveedor de correo constituye además un efecto externo que no puede incluirse en una transacción
atómica junto con PostgreSQL y RabbitMQ.

Confirmar un mensaje antes de enviar permite pérdidas. Confirmarlo después permite duplicados si
el proceso termina entre la aceptación del proveedor y la persistencia del resultado.

## Decisión

Adoptar semántica al menos una vez con:

- mensajes y colas durables;
- publisher confirms y consumer acknowledgements manuales;
- `message_id` único persistido en un inbox/registro de entregas;
- ack solo después del resultado final persistido;
- retries demorados y limitados mediante colas TTL y dead-letter exchanges;
- DLQ para contratos inválidos, errores permanentes e intentos agotados;
- preferencia por un proveedor de correo con clave de idempotencia.

## Consecuencias

- Los consumidores y operaciones internas deben tolerar redelivery.
- Se requiere PostgreSQL y migraciones desde el primer incremento confiable.
- Con SMTP puro queda una ventana residual de duplicación que debe documentarse y monitorearse.
- No se promete exactamente una vez a los productores.
- No se usa requeue inmediato e ilimitado como mecanismo de retry.

## Política aplicada a recuperación de contraseña

El token vence a los 10 minutos según `expires_at`. El servicio deja de iniciar envíos un minuto
antes. Hay un intento inicial y hasta tres reintentos con esperas de 1, 2 y 4 minutos. Los errores
SMTP 5xx se consideran permanentes; los demás errores se reintentan hasta agotar intentos o
vencer la ventana. El esquema y las transiciones se detallan en
[message-delivery.md](../message-delivery.md).
