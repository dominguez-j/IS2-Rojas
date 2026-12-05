# Avatares y servicio de perfiles

El servicio de perfiles emite la URL PUT V4 de cinco minutos y controla la
selección por secuencia de solicitud. FS valida la generación cargada y
publica el resultado. Una aprobación anterior a otra ya elegida no desplaza
al avatar vigente y genera una baja. La descarga apunta a una generación con
URL temporal; retirar el avatar no revoca de inmediato las URLs ya emitidas.

Rechazo, reemplazo, eliminación explícita y vencimiento definitivo sin resultado
generan una obligación por upload. El vencimiento por defecto es el de la URL
más 24 horas. El servicio de perfiles conserva el avatar vigente si caduca otro
intento y una aprobación tardía no restaura intentos cancelados. La baja lógica
del usuario por sí sola no inicia la limpieza de imágenes.

El publicador externo guarda obligación y mensaje en una transacción. Por defecto,
usa el vencimiento de la URL más un minuto como `not_before`. Reenvía con el
mismo `event_id` y contenido y espera confirm del broker. Si falta confirmación de
baja, espera el intervalo configurado desde `max(not_before, published_at)`
(24 horas por defecto) antes de solicitar otro ciclo. El nuevo ciclo cambia
`event_id` e incrementa `request_no` y conserva identidad, fecha y motivo de la
obligación. Una confirmación de un ciclo anterior conocido puede cerrar la baja.
El consumidor externo guarda inbox y confirmación en el mismo commit antes del ACK.

[Solicitud de baja](../contracts/AVATAR_DELETION.md) ·
[Confirmación](../contracts/AVATAR_DELETION_RESULT.md) ·
[Procesamiento en FS](detailed/OPERATION_COORDINATION.md)
