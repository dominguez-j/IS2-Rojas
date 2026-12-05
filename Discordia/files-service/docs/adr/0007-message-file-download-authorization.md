# ADR 0007 · Autorización de descargas de adjuntos de mensajes

Decisión de diseño acordada para JIRA-369. La descarga de canal corresponde a
F5 y la descarga de mensajes directos (DM), a F6.

FS expone la solicitud de descarga por `upload_id` detrás del Gateway. El
cliente recibe una URL firmada y descarga el archivo directamente de GCS.
Messaging Service conserva los mensajes, sus vínculos con adjuntos y las
conversaciones directas. FS requiere una generación del objeto confirmada
en GCS y un vínculo activo con un mensaje publicado.

Para canal, FS consulta por HTTP a Servers Service para resolver `view_channels`
y a MS para comprobar que el vínculo siga activo. Cada servicio responde desde
su estado vigente. FS conserva la reserva y MS determina la vigencia del vínculo.

El Gateway valida la sesión y transmite el actor autenticado con su identidad
de servicio de Cloud Run. FS autoriza a esa identidad a emitir URLs. La firma fija la generación, vence en cinco
minutos y fuerza descarga como adjunto. El endpoint devuelve `Cache-Control: no-store`.

Para un DM, FS pide por HTTP una decisión conjunta a MS en cada solicitud
de firma. MS verifica el acceso de lectura a la conversación y el vínculo del
`upload_id` con un mensaje publicado, vigente y visible, a partir del estado
confirmado. FS firma únicamente con una autorización positiva de esa consulta.
Las llamadas entre servicios requieren identidad autenticada. Si MS falla o
la consulta vence, FS devuelve `503` y suspende la firma.

El borrado en canal o DM invalida nuevas autorizaciones desde el commit en MS.
El retiro del vínculo o una revocación del acceso a la conversación
tienen el mismo efecto. Las consultas posteriores leen el cambio de inmediato,
sin esperar la propagación de un evento ni el vencimiento de un caché. Una
solicitud en curso que ya obtuvo autorización antes del commit puede terminar
de firmar. Las URLs emitidas conservan cinco minutos de vigencia desde la firma.

Estas llamadas HTTP son una excepción a la [política async-first](0002-service-boundaries.md).
En canal, FS consulta a SS y MS al firmar. En DM, una consulta a MS por firma
resuelve permiso y vínculo juntos.

## Evolución según el tráfico

El volumen actual de usuarios es nulo y aún faltan métricas de carga y descarga.
La consulta directa mantiene el flujo simple en esta versión. Su costo es una
llamada HTTP a MS por solicitud de firma de DM, con la latencia y disponibilidad
de MS en el camino de descarga. El flujo agrega cero operaciones de autorización
a Upstash.

Si el volumen, la latencia o los errores muestran que estas consultas empiezan
a limitar a MS, migrar a un caché que actúe como autoridad local de FS, con TTL
fijo e invalidación por eventos. El mismo patrón podrá aplicarse luego a canales.
Evaluar cuántas solicitudes repiten usuario y adjunto dentro del TTL, el ahorro
real de llamadas a MS y el costo de las lecturas, escrituras e invalidaciones
del caché. La migración agrega publicación y consumo confiable de eventos y una
ventana en la que una autorización cacheada puede seguir vigente hasta que FS
aplique la invalidación o venza el TTL.

## Baja de adjuntos vinculados

Messaging puede solicitar el borrado físico de la generación vinculada por
LavinMQ. FS admite el comando de forma durable y publica el resultado. El
borrado lógico y la autorización de futuras descargas siguen regidos por el
contrato de canales o mensajes directos. Una URL ya emitida puede funcionar
hasta el borrado físico o su vencimiento. Ver [baja de adjuntos vinculados](../../contracts/LINKED_ATTACHMENT_DELETION.md)
y [cierre de reservas abandonadas](../../contracts/MESSAGE_ATTACHMENT_CLEANUP.md).

Los pasos de implementación están en el [plan del ticket 369](../plans/MESSAGE_FILE_UPLOAD_PLAN.md).
