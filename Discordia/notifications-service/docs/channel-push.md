# Notificaciones push de canales (F4)

NS habilita cada ámbito explícitamente con `PUSH_DM_SIMULATION_ENABLED` y
`PUSH_CHANNEL_SIMULATION_ENABLED` (ambos `false` por defecto). Los nombres
históricos de estos flags controlan consumo, no la elección del proveedor.
MS publica los mensajes y SS debe implementar el protocolo de permisos v2.
NS usa PostgreSQL directo, sin pooler, para snapshots, correlación y coordinación
entre réplicas, y comparte exchanges y vhost con SS y MS. No usa Redis.
En QA, `PUSH_EXPO_ENABLED=false` usa el simulador, que
escribe `push.chat.simulated` por intento con el ID del mensaje.

NS usa las membresías de SS para calcular bindings de servidor. Los eventos
de invalidación y las respuestas de SS actualizan el estado de autorización.
Para cada mensaje de canal, NS obtiene los lectores efectivos mediante
`server.channel.readers.v2`. Los bindings admiten eventos y la lista de
lectores determina los destinatarios posibles.

La transición de reconciliación, persistencia y recuperación está en el
[plan de push sin Redis](plans/plan-push-sin-redis.md). Los requisitos de
despliegue y reversión deben verificarse antes del corte. El worker de F5 aplica
trabajo durable y recupera pendientes en ventanas de 12 h; se retiraron los
bucles globales de 5 s y el barrido Redis de sesiones revocadas.

NS excluye al autor y selecciona en PostgreSQL las instalaciones activas de
lectores que no hayan silenciado al autor, el canal o el servidor. Se puede usar
`PUT`, `GET` o `DELETE` en `/api/v1/notifications/mutes/server/{target_id}` y
`/api/v1/notifications/mutes/channel/{target_id}` a través de GW con el JWT del
dueño de la preferencia. NS recibe el [principal por cabeceras](push-installations.md).
`PUT` acepta `{"duration":"0d0h5m"}` o `{"duration":""}` para
silenciar indefinidamente. Las rutas de silencio de usuario conservan su contrato.

Ejecutar `make test-qa` con las revisiones de MS y SS que publican los contratos
del ticket 370. El [QA efímero](qa-compose.md) prueba la selección y los silencios
con servicios reales.
