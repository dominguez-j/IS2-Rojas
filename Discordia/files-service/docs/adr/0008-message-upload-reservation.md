# ADR 0008 · Reserva de adjuntos por HTTP

Decisión acordada para JIRA-369. MS conserva la autorización de envío y pide a
FS una reserva por HTTP autenticado. FS conserva el intento y devuelve su ID y
la URL firmada en la misma respuesta. El cliente usa la URL directamente en GCS.

Esta es una excepción a la [política async-first](0002-service-boundaries.md).
El cliente necesita la reserva para completar la preparación iniciada en MS. Un
comando y un evento de respuesta requerirían correlacionar una espera o agregar
un paso al protocolo. HTTP acopla la disponibilidad de la preparación a FS.
Tras un timeout, MS reenvía la misma clave para recuperar el intento original.

La autenticación usa ID tokens de Google durante el despliegue en Cloud Run. El
adaptador HTTP comprueba al invocador y entrega al caso de uso el actor y los
datos de la reserva. La identidad de infraestructura queda fuera de su modelo.
El [contrato de reserva](../../contracts/MESSAGE_UPLOAD_RESERVATION.md) define
las garantías y el [plan para Azure](../plans/MESSAGE_UPLOAD_AUTH_AZURE.md)
cubre el cambio de identidad.

La consulta HTTP interna del estado de carga usa la misma identidad de servicio.
Permite comprobar si un reintento de PUT con resultado ambiguo corresponde a una
generación que FS ya registró. También permite que Messaging resuelva una
consulta puntual de un lector después de comprobar el vínculo y el acceso al
mensaje. Es una lectura bajo demanda y no requiere un poller ni publicación
adicional por cada finalización. El envío del mensaje puede completarse con el
adjunto pendiente. Ver [contrato de consulta](../../contracts/MESSAGE_UPLOAD_RESERVATION.md#consultar-el-estado-de-una-carga).
