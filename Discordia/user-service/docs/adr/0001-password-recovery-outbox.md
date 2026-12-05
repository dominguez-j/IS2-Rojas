# ADR 0001: recupero de contraseña con outbox

## Estado

Aceptada.

## Decisión

La solicitud HTTP guarda en una única transacción PostgreSQL el token de recupero
hasheado y un evento en la tabla `outbox_events`. La respuesta no espera el envío
del correo. Un publicador en segundo plano entrega el evento a RabbitMQ y lo marca
como publicado sólo después de recibir la confirmación del broker.

Notifications Service consume el evento de forma asíncrona, registra cada
`message_id` para hacerlo idempotente y luego invoca al proveedor SMTP. Si el
proveedor falla, el mensaje se rechaza para permitir el reintento de RabbitMQ.

Al cambiar la contraseña, User Service actualiza la contraseña, invalida los
tokens de recupero y guarda el evento `UserPasswordChanged.v2` en otra única
transacción PostgreSQL. Gateway consume ese evento y elimina de Redis todos los
refresh tokens conocidos del usuario. V2 identifica la cuenta mediante `username`;
V1 utilizaba el UUID eliminado por la migración de identidad.

## Por qué

- Generar y persistir el token debe ser síncrono: el sistema no puede responder
  éxito si ni siquiera aseguró la solicitud.
- Enviar correo es lento y depende de un proveedor externo; hacerlo asíncrono
  reduce la latencia HTTP y permite reintentos sin que el usuario repita la
  operación.
- Publicar directamente a RabbitMQ después del `commit` puede perder el correo si
  el proceso cae entre ambos pasos. El outbox conserva el evento junto con el
  cambio de negocio.
- PostgreSQL y Redis no comparten una transacción ACID. La revocación es por eso
  eventualmente consistente e idempotente. Los access tokens ya emitidos vencen
  por su TTL; los refresh tokens quedan revocados al procesarse el evento.

## Consecuencias

El endpoint devuelve `202 Accepted` aun cuando el correo todavía no fue enviado.
Puede haber entregas duplicadas desde el outbox, por lo que el consumidor debe ser
idempotente. Si RabbitMQ o SMTP están temporalmente caídos, el pedido permanece
persistido y se reintenta fuera del hilo de la petición HTTP.
