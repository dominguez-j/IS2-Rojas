# Permisos v2 para Notifications Service

Activar con `PUSH_PERMISSION_V2_ENABLED=true` después de habilitar el
contrato v2 coordinado con Notifications Service (NS). Server Service (SS)
continúa publicando los avisos v1 que usa Messaging Service.

Los comandos de generación, cambios de permisos y respuestas a snapshots
salen por el exchange `server.events`. SS recibe solicitudes de snapshots
y resultados de NS por `request-to.server`, en `server.push-permissions.v2`.
Los mensajes v2 de generación y aplicación se correlacionan por el ID del
pedido y la generación indicada en la respuesta.

## Entrega de cambios

La mutación de permisos, las revisiones y la obligación de notificar se
guardan en la misma transacción. Una réplica reclama cada intento con un
token y un lease. El publisher confirm registra aceptación del broker.
La obligación se cierra cuando SS recibe `applied` de NS para ese ID y
generación.

El primer intento es inmediato. Las esperas siguientes son 15, 30, 45,
60, 60, 60 y 60 minutos. El octavo despacho sale a las 5 h 30 min si se
cumple la cadencia. Tras la espera final, SS registra el agotamiento con
`push.permissions.delivery_exhausted` y conserva la obligación.

LavinMQ despierta las comprobaciones con colas de TTL de 15, 30, 45 y 60
minutos. Todas redirigen la señal a `server.push-permissions.wake.v2`.
PostgreSQL conserva la fecha del próximo intento y el worker toma trabajo
vencido al recibir la señal o al arrancar.

## Generación y snapshots

SS empieza pidiendo la primera asignación a NS y guarda la generación tras
la confirmación de su activación. La ventana regular ocurre a las 03:00 de
Argentina. Si SS arranca después, recupera la última ventana mediante la
misma clave de calendario. El intento tardío conserva la siguiente ventana a
las 03:00 del próximo día. Un pedido de generación sin respuesta vuelve a
intentarse tras 1 y 2 minutos. Después, la tarea limita las pruebas a una
por hora y conserva la identidad del pedido.

Ante `GENERACION_PASADA`, SS admite la sincronización y anota la señal
interna en el outbox en la misma transacción. Después vuelve a leer las
revisiones vigentes y reenvía las obligaciones pendientes con sus IDs
originales. NS obtiene los permisos efectivos por los pedidos v2 de
lectores y membresías. SS lee los datos, la revisión y la generación desde
el mismo snapshot transaccional.
