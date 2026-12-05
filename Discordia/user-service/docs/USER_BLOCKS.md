# Bloqueo de usuarios

User Service es la fuente de verdad de los bloqueos. Un bloqueo es una relación dirigida
(`blocker_username`, `blocked_username`), pero la política de contacto es **bidireccional**:
si existe una fila en cualquier dirección, ninguna de las dos partes puede iniciar un DM ni una
llamada privada. El historial anterior no se borra.

## API pública

Todas las rutas requieren el JWT del usuario autenticado. El `username` del bloqueador sale del
token, nunca del body.

```text
GET    /api/v1/users/me/blocks
PUT    /api/v1/users/me/blocks/{username}
DELETE /api/v1/users/me/blocks/{username}
```

- `GET` devuelve `{"items":[{"username":"mateo","createdAt":"..."}]}`.
- `PUT` es idempotente y responde `204`. No permite bloquearse a uno mismo (`422`) y el destino
  debe existir y estar activo (`404`).
- `DELETE` es idempotente y responde `204`.

## API interna

```text
GET /internal/users/dm-policy?sender=<username>&recipient=<username>
Authorization: Internal <INTERNAL_SERVICE_SECRET>

{"recipientExists": true, "blocked": false}
```

`blocked` es verdadero si existe un bloqueo en cualquiera de las dos direcciones. Messaging y
Voice la consultan antes de iniciar un contacto y fallan cerrado si User Service no responde.

## Persistencia

La migración `V23__user_blocks.sql` crea `user_blocks` con PK compuesta, check contra
auto-bloqueo, FKs a `users(username)` con `ON DELETE CASCADE` e índice por `blocked_username`.
