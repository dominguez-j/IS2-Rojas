# ADR 0006: confirmación y reintento de bajas de avatar

> Las reglas de vencimiento, baja lógica, contratos de baja y publicación que
> resulten incompatibles quedan sustituidas por [ADR 0008](0008-avatar-upload-family-and-durable-outbox.md).

Estado: aceptado para `users-service`.

## Decisión

Una baja es una obligación persistida, distinta del mensaje que solicita ejecutarla
y del estado visible del avatar. Se conserva en `avatar_deletions` hasta recibir
un resultado del servicio de imágenes que confirme todos los objetos y generaciones autorizados.
La recepción del broker solo marca publicación en outbox.

La identidad de la baja depende de la acción de eliminar, el intento de carga y
el conjunto exacto de referencias. No depende del motivo descriptivo, la fecha
del reintento ni el avatar vigente. Pedir otra vez la misma baja no reemplaza
su registro ni su payload original.

Cada ciclo tiene un número creciente y un event_id propio. El transporte repite
el mismo evento; el reintento de negocio crea otro evento, conservando deletion_id.
Por defecto se espera 24 horas desde max(not_before, published_at) y se revisa cada
minuto. Sin publicación confirmada no se crea otro ciclo. No hay máximo de ciclos
ni recuperación en ráfaga de intervalos omitidos tras una caída.

Los handlers de reintento y confirmación bloquean la fila de la baja dentro de su
transacción. Así varias instancias no avanzan el mismo ciclo, ni una confirmación
concurrente regresa una baja a pendiente. Baja y outbox se guardan juntos;
finalización e inbox también. No se sostiene el lock durante llamadas al broker.
Una confirmación válida de un ciclo anterior puede completar la baja actual.

Los datos de baja no tienen foreign key al intento o al usuario: borrar esas filas
no debe perder la obligación de limpiar GCS ni bloquear otras historias. Cualquier
purga futura debe conservar bajas pendientes y sus mensajes. La migración V17
recupera bajas históricas del outbox sin cambiar sus eventos; registra una identidad
de baja determinista y conserva el event_id histórico del primer ciclo.

## Alcance y consecuencias

Se mantienen el outbox compartido y la cola de validación. Se agrega un inbox propio
para confirmación de baja, con su cola y DLQ, sin convertir el inbox de validación
en un registro de todos los eventos del servicio.

El comando actual es v2: `request_no` y routing key `avatar.delete.v2`.
Mensajes históricos v1 no se reescriben; el siguiente ciclo se genera en v2.
La confirmación v1 conserva `request_number`, outcome y referencias exactas.
Se incorpora AvatarObjectsDeletionCompleted.v1. El servicio de imágenes debe tolerar duplicados,
coalescer solicitudes nuevas mientras una tarea siga activa, reactivar agotadas
y recuperar confirmaciones de bajas completadas mediante su outbox.

Se conservan marcadores permanentes en las claves pendiente y validada para
bloquear cargas/copias tardías. Los PUT V4 firman `x-goog-if-generation-match: 0`;
UUID nunca reutilizado. Lifecycle conserva los marcadores y lectores los excluyen.

No se agrega reconciliación de cargas sin resultado, confirmación parcial ni un
resultado de fallo que cierre la baja. El borrado real y la retención propia de GCS
siguen siendo responsabilidad del servicio de imágenes y del proveedor.

Ver [contratos](../AVATAR_EVENTS.md), [flujo](../AVATAR_FLOW.md) y
[configuración](../CONFIGURATION_VAULTS.md).
