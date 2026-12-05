# ADR 0005: consulta, eliminación y fallback del avatar

> Las reglas de vencimiento, baja lógica, contratos de baja y publicación que
> resulten incompatibles quedan sustituidas por [ADR 0008](0008-avatar-upload-family-and-durable-outbox.md).

Estado: aceptado.

## Decisión

Users-service conserva la selección del avatar y las preferencias visuales del
perfil. GET firma exclusivamente la generación del objeto validado vigente,
por cinco minutos. No realiza una llamada al worker ni transmite los bytes.

Una fila opcional en `avatar_settings` guarda el color elegido y la última
secuencia de solicitud eliminada. Un color ausente utiliza el default configurable
del vault. El color es un value object `#RRGGBB`; no pertenece al objeto de GCS.

DELETE cancela todas las solicitudes registradas hasta ese momento, además de
retirar el avatar actual. La marca de secuencia impide que una aprobación tardía
restaure un avatar eliminado. Los registros de intentos conservan el orden;
cualquier futura purga debe preservar una secuencia monotónica por usuario.

Las mutaciones usan el mismo bloqueo de propietario que el registro y la
validación. El outbox participa de la misma transacción que la eliminación.
La eliminación física permanece asincrónica y usa generaciones exactas. No se
promete revocar inmediatamente URLs de descarga previamente emitidas.

Se expone la consulta privada de intentos para observar el resultado asincrónico
sin confundir el éxito de una carga a GCS con la aprobación del avatar. Los demás
usuarios autenticados solo pueden leer el avatar y su color.

## Consecuencias

Se agrega la migración V15 sin cambiar tablas de otras historias. Tras integrar
main, las migraciones de intentos y preferencias de avatar se numeran V14 y V15
para evitar colisiones con V12 (estado de cuenta) y V13 (PIN de dispositivo).
Si las versiones anteriores de avatar ya se aplicaron a una base persistente,
su historial Flyway requiere una conciliación específica antes de desplegar;
renombrar archivos no actualiza ese historial ni se deben borrar datos para resolverlo.
BIS implementa validación y bajas y recibe eventos de GCS por Pub/Sub.
Su despliegue y configuración deben verificarse. La limpieza de cargas sin resultado
requiere reconciliación o retención adicional fuera de este cambio.

Ver [contrato HTTP y explicación de GET y DELETE](../AVATAR_API.md) y
[explicación del broker, inbox y outbox](../AVATAR_FLOW.md).
