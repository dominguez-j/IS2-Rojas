# ADR 0008: baja por upload y outbox propio de avatares

Estado: aceptado por el usuario. Sustituye las reglas incompatibles de ADR 0003 y 0006.

## Decisión

El plazo de confirmación existente (24 horas desde que vence la URL por defecto)
es definitivo. Se conserva el avatar anterior; al vencer el intento nuevo, se
guardan cancelación, obligación de baja y publicación en una transacción. No hay
gracia adicional. Un resultado posterior queda como auditoría sin restaurar el avatar.

La baja lógica no altera las imágenes: la selección y el procesamiento asíncrono
continúan, sin la regla OWNER_INACTIVE. Las APIs mantienen sus restricciones de acceso.

La baja v3 identifica una familia por upload_id; la confirmación v2 no enumera objetos.
La identidad nueva depende del upload, no de generaciones. Los IDs históricos se
conservan y no se fusionan obligaciones destructivamente.

avatar_outbox conserva mensajes, reservas, siguiente intento y fallos. Los mensajes
anteriores permanecen intactos en outbox_events, pero el publicador compartido
excluye exclusivamente los tipos históricos y actual de baja de avatar.
Una migración Flyway reconstruye obligaciones legacy, genera una solicitud v3 por
obligación pendiente y enlaza sus eventos originales para auditoría. Un conflicto
aborta la migración; no se descartan datos ni se inventa publicación confirmada.
Obligaciones legacy OWNER_INACTIVE pendientes se retiran con withdrawn_at, sin
emitir otra baja ni declarar que los objetos fueron borrados.

## Razón y límites

No se puede exigir una generación al consumidor que nunca recibió validación.
Separar el outbox evita cambiar el formato de los mensajes destinados a mensajería
y permite recuperación por reservas únicamente en el flujo de avatares.

El contrato se cambia con corte coordinado; BIS está vacío, pero el outbox de perfiles
no. No se ejecutan migraciones reales automáticamente desde una sesión del agente.
Los placeholders permanecen. La firma y el traslado de reglas desde repositorios
de BIS quedan fuera de esta entrega.
