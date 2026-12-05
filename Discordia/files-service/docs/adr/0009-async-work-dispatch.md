# ADR 0009 · Despacho interno de trabajo asíncrono por LavinMQ

Estado: aceptado. La [configuración vigente](../detailed/CONFIGURATION.md)
describe los modos por eventos del outbox, las bajas de avatares y emojis, la
validación, las miniaturas y la reconciliación.
El [plan de migración](../plans/ASYNC_WORK_DISPATCH_MIGRATION.md) organiza el
retiro de los ciclos de un segundo por flujo.

## Contexto

FS consulta PostgreSQL para reclamar validaciones, miniaturas, bajas y publicaciones
de outbox. Con los intervalos actuales, también consulta cuando no hay trabajo.
Queremos reducir ese tráfico y conservar la recuperación automática de operaciones
admitidas. El patrón de despacho interno (*self-polling*) permite ajustar el costo,
la garantía de entrega y la latencia de recuperación según el contrato de cada flujo.

## Decisión

1. **Admisión durable.** Registrar recepción, tarea e intención de publicar en el
   outbox en una transacción corta. Confirmar la entrada después del commit. Si el
   contrato responde `Aceptado`, significa que el pedido quedó admitido para procesarse.
   Cada contrato define garantías inmediatas adicionales y, si corresponde, una
   confirmación asíncrona de resultado.
2. **Despacho después del commit.** Intentar publicar la intención inmediatamente,
   fuera de la transacción. Un exchange directo enruta hacia una cola durable del
   flujo, compartida por las réplicas con consumo por suscripción. Usar mensajes
   persistentes, confirmaciones de publicación y manejo de mensajes sin ruta. La
   aceptación del broker queda registrada en el outbox. La tarea conserva su
   identidad, estado y fecha de elegibilidad, incluso después de ese registro.
3. **Consumo y ACK.** Deduplicar el consumo con inbox. En FS, reclamar la tarea
   atómicamente con token, reserva y reloj de PostgreSQL. Ejecutar las integraciones
   fuera de transacción. Hacer ACK de la entrega interna después de persistir el
   desenlace terminal y los eventos de resultado que correspondan. Una reentrega
   de trabajo terminal se confirma sin repetir sus efectos. Si aún hay una reserva
   vigente, diferir la ejecución sin consumir un intento técnico. Las
   precondiciones por generación y el token protegen los efectos en GCS y la
   consolidación frente a solapamientos. Otros servicios pueden ajustar sus
   garantías de exclusividad según el flujo.
4. **Reintento y entrega diferida.** Registrar los fallos técnicos en el estado
   durable. Un fallo reintentable solicita reentrega con demora y respeta la
   elegibilidad persistida. Para fechas como `not_before`, usar entrega diferida
   cuando la versión desplegada de LavinMQ la admita. Al detectar una desconexión,
   el broker reencola las entregas pendientes. El timeout del consumidor también
   puede provocar reentrega por cierre de canal. El backoff automático configurado
   en la cola se aplica al `NACK` o `reject` explícito con reencolado. Dimensionar
   timeout y prefetch por flujo.
5. **Respaldo de FS cada 12 horas o más.** Mantener los barridos indispensables por flujo,
   con activación configurable. Buscar publicaciones que siguen pendientes y,
   por separado, tareas elegibles que siguen sin avanzar vencida su ventana de
   recuperación, incluso si su outbox figura enviado. Reemitir solo trabajo
   recuperable y conservar su identidad lógica. Las tareas admitidas sobreviven en
   PostgreSQL durante una caída del broker. La reentrega de LavinMQ es la vía
   habitual de recuperación ante la caída de una réplica. La recuperación de una
   entrega perdida puede esperar al próximo barrido. Las operaciones GCS con
   resultado incierto conservan la [coordinación vigente](../detailed/OPERATION_COORDINATION.md).

En FS, el ACK de **entrada** corresponde al comando de baja de LavinMQ o al
evento de validación de Pub/Sub. El de **ejecución** corresponde a la intención
interna. Se conservan los límites de persistencia y recuperación del
[ADR 0003](0003-inbox-outbox.md).

Un flujo puede admitir subflujos durables. Por ejemplo, la validación guarda
el desenlace y admite la publicación y la miniatura en la misma transacción.
Solicita el despacho poscommit antes del ACK del subflujo de validación.
La publicación completa su propia tarea al confirmar el envío con el broker
y persistir el desenlace; el servicio destinatario procesa el mensaje por su cuenta.

## Consecuencias

El trabajo habitual se inicia con una entrega y un reclamo por identidad. Los
barridos por lote y la reconstrucción de señales se reservan para recuperación.
La disponibilidad del broker influye en la latencia de despacho. Hay que
dimensionar el barrido según el atraso tolerado y el volumen pendiente.

Correlacionar `task_id`, `message_id`, `x-delivery-count` cuando esté disponible y
el contador técnico durable. Una republicación obtiene un presupuesto de entregas
nuevo en el broker. Emitir `ERROR` con códigos distintos para el agotamiento
técnico persistido y para el agotamiento de entregas observado en la DLQ.

Verificar tres puntos de fallo al implementar cada flujo. Una caída entre commit
y publicación y una pérdida posterior a la confirmación del broker se recuperan
con el barrido. Una caída durante la ejecución antes del ACK se recupera por
reentrega.

Se consideró mantener polling frecuente por su simplicidad y despacho predecible,
o espaciarlo como único mecanismo. El despacho por mensajes concentra las
consultas en trabajo real y permite tolerar un barrido más espaciado para las
excepciones.
