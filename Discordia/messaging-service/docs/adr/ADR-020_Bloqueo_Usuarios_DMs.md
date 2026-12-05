# ADR-020 — Bloqueo bidireccional de usuarios en DMs

## Estado

Aceptado e implementado.

## Contexto

La historia **Bloquear y desbloquear usuarios** pertenece a User Service: allí viven las cuentas y
los perfiles. La historia de DMs exige que, si A bloqueó a B, B no pueda enviarle mensajes. Por
coherencia y seguridad, el contacto se corta en ambas direcciones: mientras exista un bloqueo,
ninguno de los dos puede iniciar un DM.

Messaging ya consultaba a User Service para saber si el destinatario existía. Esa consulta se
reemplaza por una política de contacto que responde ambas cosas en una sola llamada.

## Decisión

Antes de crear la conversación o preparar un adjunto de DM, Messaging llama:

```text
GET {USER_SERVICE_URI}/internal/users/dm-policy?sender=<username>&recipient=<username>
Authorization: Internal <INTERNAL_SERVICE_SECRET>

{"recipientExists": true, "blocked": false}
```

Reglas:

- `recipientExists = false` → `recipient_not_found`;
- `blocked = true` → `blocked`;
- error, timeout, 401 o respuesta inválida → `internal_error` (fail-closed).

La consulta se hace después de resolver la idempotencia por `nonce`: un reintento de un mensaje
ya persistido devuelve el mensaje existente aunque después haya aparecido un bloqueo. El bloqueo
no borra mensajes ni conversaciones; solo impide nuevos contactos. La misma política se aplica al
inicio de llamadas privadas en Voice Service.

## Consecuencias

### Positivas

- Una sola llamada resuelve existencia y bloqueo.
- User Service sigue siendo la única fuente de verdad; Messaging no duplica la relación.
- El historial anterior se conserva.
- El comportamiento es consistente entre DMs y llamadas privadas.

### Negativas

- Cada DM y cada preparación de adjunto depende de User Service; si está caído, se rechaza el
  contacto.
- El bloqueo es más estricto que el criterio mínimo: también impide que quien bloqueó inicie el
  contacto. Es una decisión deliberada para evitar conversaciones unidireccionales.

## Alternativas consideradas

- **Guardar bloqueos en Messaging:** duplicaría datos de User Service y no serviría para Voice.
- **Bloquear solo al usuario bloqueado:** permitiría que quien bloqueó siga iniciando contacto,
  contradiciendo el objetivo de controlar quién puede contactarlo.
- **Consultar la política solo después de crear la conversación:** podría dejar conversaciones
  vacías o mensajes persistidos que luego habría que compensar.
