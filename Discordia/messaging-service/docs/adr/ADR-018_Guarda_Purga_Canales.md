# ADR-018 — Guarda transaccional entre envío y purga de canales

## Estado

Aceptado e implementado.

## Contexto

Server Service publica `channel.deleted` de forma transaccional y Messaging purga físicamente
los mensajes del canal. El envío de un mensaje autoriza contra Server Service y después inserta
en la base de Messaging.

Entre ambas operaciones hay una ventana: el canal puede eliminarse y su purga puede completarse
antes de que el `INSERT` del mensaje en vuelo haga commit. Como las bases son distintas, no hay
una foreign key ni una transacción común que impida el huérfano. La purga es idempotente, pero
no alcanza si el mensaje todavía no existía cuando se ejecutó el `DELETE`.

## Decisión

Se agrega la tabla `scope_guards(scope_type, scope_id, deleted_at, PRIMARY KEY(...))`.

- **Envío:** dentro de la misma transacción del mensaje, hace
  `INSERT ... ON CONFLICT DO NOTHING` de la guarda y la lee con `FOR SHARE`. Si `deleted_at` no
  es nulo, rechaza con `channel_not_found`. Varios envíos del mismo canal comparten el bloqueo.
- **Purga:** en una sola transacción hace un `UPSERT` de la guarda con `deleted_at = now()` y
  ejecuta el `DELETE` de los mensajes. El `UPSERT` espera a los envíos que ya tienen la guarda
  compartida; los envíos que llegan después esperan el commit de la purga y ven la marca.
- La guarda se conserva aunque el canal ya no exista: un UUID de canal no se reutiliza. Es una
  fila por canal, no por mensaje.
- Si la purga falla, la transacción revierte la marca y los mensajes; el evento se reencola y
  se reintenta. Una repetición vuelve a marcar y borrar sin efectos adicionales.

## Consecuencias

### Positivas

- La ventana entre autorización e inserción deja de producir mensajes huérfanos.
- El envío normal mantiene paralelismo entre mensajes del mismo canal gracias a `FOR SHARE`.
- La purga sigue siendo idempotente y tolerante a redelivery.
- No se agregó infraestructura nueva ni una transacción distribuida.

### Negativas

- Toda escritura de canal hace una lectura bloqueante adicional de la guarda.
- La tabla conserva una fila por canal; el crecimiento es acotado y previsible.
- La coordinación usa bloqueos de PostgreSQL, por lo que queda atada al motor elegido.

## Alternativas consideradas

- **Advisory locks:** resuelven la exclusión sin una tabla, pero la clave debe calcularse igual
  en todos los caminos y el bloqueo es global a la base. La guarda persistente además documenta
  el estado de baja para futuras lecturas.
- **Reintentar la purga después de un tiempo:** reduce la ventana, pero no la cierra; un envío
  lento puede insertar después del último reintento.
- **Insertar primero y borrar si la autorización falla:** traslada la carrera al período entre
  la autorización y el borrado, y deja mensajes visibles para otros lectores.
- **Resolver la purga en Server Service:** viola la propiedad de datos de cada servicio
  (ADR-002); Server no puede borrar filas de la base de Messaging.
