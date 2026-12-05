# ADR 0005: Descartar comandos de correo terminales sin DLQ

- Estado: aceptada
- Fecha: 2026-10-02

## Contexto

El comando `email.send.v1` corresponde por ahora a recuperación de contraseña. El enlace vence
a los diez minutos y el servicio deja de iniciar envíos un minuto antes. No existe un proceso
operativo para inspeccionar o reprocesar mensajes fallidos de una DLQ; reenviar un enlace viejo
sería inútil o incorrecto.

## Decisión

- No declarar una DLQ ni un exchange de fallos terminales para esta capacidad.
- Un contrato inválido se registra sin incluir el cuerpo y se confirma (`ack`): no genera inbox.
- Un error permanente o intentos agotados se registra como `FAILED` en el inbox y luego se
  confirma; si falla la persistencia, no se confirma y se solicita redelivery.
- Un mensaje vencido se registra como `EXPIRED` y se confirma sin enviar correo.
- La cola principal no configura DLX; cuando LavinMQ agota su `x-delivery-limit` en redeliveries
  de infraestructura, descarta el mensaje. Esto puede ocurrir antes de los reintentos demorados
  del proveedor y se acepta temporalmente. Requiere observabilidad para detectar pérdidas.
- Se conservan las colas de retry con TTL y su `x-dead-letter-exchange` hacia
  `notifications.commands`: ese DLX reutiliza el exchange existente para devolver mensajes a
  la cola principal, **no** los manda a una DLQ.
- Se conservan los argumentos heredados de RabbitMQ en la topología por decisión del proyecto;
  no se les atribuyen garantías quorum en LavinMQ. Ver [ADR 0004](0004-lavinmq-cloudamqp.md).

## Consecuencias

Después del `ack` no queda una copia del payload terminal en el broker. PostgreSQL conserva
`message_id`, estado, intento y código de error para mensajes válidos, pero no el enlace/token.
Los contratos inválidos solo dejan un log mínimo. Para diagnosticar el descarte automático al
agotar `x-delivery-limit` se requieren métricas/alertas del broker y pruebas de integración.
Si se incorpora otra notificación o un requisito de auditoría/reproceso, su política de DLQ
debe decidirse por separado; esta decisión no la prohíbe para futuros eventos.

## Referencias

- [Acknowledgements y delivery limit de LavinMQ](https://lavinmq.com/documentation/consumer-acknowledgements)
- [TTL y dead-lettering en LavinMQ](https://lavinmq.com/documentation/ttl)
