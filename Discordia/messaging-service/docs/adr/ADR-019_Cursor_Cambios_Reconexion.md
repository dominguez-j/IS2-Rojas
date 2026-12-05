# ADR-019 — Cursor de cambios para el catch-up de reconexión

## Estado

Aceptado e implementado.

## Contexto

El delta de reconexión pedía `subscribe {channelId, afterSeq}` y devolvía las filas con
`seq > afterSeq`. `seq` conserva el orden histórico y no cambia cuando un mensaje se edita o
se borra lógicamente.

Por eso, si un cliente estaba desconectado cuando se editó o borró un mensaje que ya tenía, al
reconectar no recibía nada: el `seq` original quedaba por debajo del cursor. El cliente seguía
mostrando contenido viejo o un mensaje eliminado hasta recargar el historial.

## Decisión

Cada mensaje tiene dos valores:

- `seq`: BIGSERIAL que ordena el historial y no cambia.
- `change_seq`: BIGSERIAL que se asigna al insertar y se avanza en cada edición o borrado
  lógico. Usa la misma secuencia global de mensajes.

El cliente guarda los dos cursores por canal. En la suscripción envía:

```text
subscribe {channelId, afterSeq, afterChangeSeq}
```

El servidor devuelve las filas que cumplen cualquiera de estas condiciones:

```text
seq > afterSeq  OR  change_seq > afterChangeSeq
```

El frame distingue el tipo:

- `message.created` si `seq > afterSeq` (aunque el mensaje también se haya editado);
- `message.updated` si el mensaje ya existía antes del cursor y sigue vigente;
- `message.deleted` para tombstones nuevos o viejos.

El historial REST devuelve `nextChangeSeq` además de `nextAfter`, y cada mensaje expone
`changeSeq`. El cliente siembra ambos cursores con la página inicial y los avanza con los
eventos en vivo. Un cliente viejo que solo envía `afterSeq` conserva el comportamiento anterior.

## Consecuencias

### Positivas

- Una edición o un borrado ocurrido durante una desconexión se recupera al reconectar.
- El orden histórico sigue siendo estable: las ediciones no mueven `seq`.
- El cliente puede aplicar el cambio sobre el mensaje que ya tenía, sin duplicarlo.
- La migración es aditiva y el protocolo es compatible con clientes anteriores.

### Negativas

- Hay un cursor más en el protocolo y en el estado del cliente.
- Cada edición y borrado hace una lectura adicional de secuencia.
- El delta puede incluir una mezcla de altas y cambios; el cliente debe aplicar por `id` y no
  asumir que todos los frames son mensajes nuevos.

## Alternativas consideradas

- **Usar `updated_at` como cursor:** los timestamps no garantizan monotonía entre transacciones
  ni un orden seguro frente a relojes distintos.
- **Actualizar `seq` en cada edición:** rompe el orden histórico y hace que una edición parezca
  un mensaje nuevo, además de mover los cursores de paginación.
- **Recargar siempre la ventana completa al reconectar:** evita el problema, pero descarta el
  delta y aumenta el tráfico; no sirve para ventanas grandes.
- **Guardar un log de cambios separado:** permite histórico de revisiones, pero agrega una tabla
  y escrituras por cada cambio; el estado actual alcanza para reconciliar la vista.
