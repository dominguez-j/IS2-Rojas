# ADR 0010 — Polling indirecto mediante eventos propios

- Estado: aceptado como diseño para NS.
- Fecha: 2026-12-02.
- Origen: ADR compartido «Sistema de indirect self-polling», adaptado a NS.

## Contexto

Algunas operaciones de NS necesitan continuar después de completar el procesamiento que las
originó. Los recibos de Expo son el primer caso de este ADR. Mantener un barrido frecuente de
PostgreSQL para descubrir trabajo pendiente puede despertar el cómputo aunque no haya tareas.
Un evento interno permite ejecutar cada tarea cerca del momento en que resulta elegible.

## Decisión

1. Registrar en una misma transacción la tarea durable y su intención de publicación (outbox).
   La tarea conserva su identidad, estado, próxima fecha elegible y presupuesto de intentos.
   Después del commit, intentar el despacho con un mensaje persistente y publisher confirms.
   Marcar la publicación como confirmada después de la confirmación del broker.
2. Enrutar el evento de ejecución a una cola durable compartida por las réplicas de NS. Para
   demoras discretas, usar colas de espera con TTL por cola y retorno al enrutamiento de
   ejecución mediante DLX, siguiendo el patrón del [ADR 0004](0004-lavinmq-cloudamqp.md).
   Validar el retorno con LavinMQ real antes de adoptar el mecanismo.
3. Usar la tarea durable como registro idempotente del consumo. Reclamar solamente una tarea
   elegible con un token único y un lease con vencimiento. Reservar el número de intento
   antes de hacer I/O externo para conservar el límite tras una caída. Aplicar el resultado
   solo si el token sigue siendo el vigente y el lease no venció. Una entrega obsoleta o
   duplicada no consume otro intento.
4. Dar ACK después de persistir el estado terminal o el próximo intento con su intención de
   despacho. Ante una caída, la reentrega puede retomar el trabajo elegible cuando corresponda.
   El mecanismo debe tolerar republicaciones, reentregas y resultados de reclamos vencidos.
5. Mantener un barrido de respaldo habilitable por configuración. Recuperar intenciones de
   publicación pendientes y tareas elegibles sin avance después de su ventana de recuperación,
   incluidas las que tienen una publicación confirmada. Coordinar las réplicas también durante
   la recuperación y conservar la fecha límite y el presupuesto durable de cada tarea.

## Aplicación a recibos de Expo

Expo devuelve un ticket de aceptación. NS registra el ticket y la generación del destino.
LavinMQ entrega el evento interno al llegar la hora y NS consulta `POST /--/api/v2/push/getReceipts`
con los IDs de ticket. El resultado llega en la respuesta HTTP de esa consulta. Solo un recibo
`DeviceNotRegistered` invalida la generación registrada.

La primera espera es de 15 minutos. Duplicar la espera anterior en cada reintento con un máximo
de 60 minutos. El presupuesto es de cinco consultas por ticket. Un recibo ausente o una falla
transitoria deja la tarea pendiente si quedan tiempo e intentos. Si el quinto intento falla,
registrar un `WARN` de agotamiento e indicar el motivo sin incluir tokens ni payloads del proveedor.
El barrido de respaldo está habilitado por defecto, corre cada 12 horas y recupera entregas
perdidas o tareas abandonadas cuyo lease venció.
El plazo termina 24 horas después de la aceptación de Expo. El barrido no reinicia el presupuesto.

| Intento | Espera desde el punto anterior | Tiempo nominal desde la aceptación |
| --- | ---: | ---: |
| 1 | 15 min | 15 min |
| 2 | 30 min | 45 min |
| 3 | 60 min | 1 h 45 min |
| 4 | 60 min | 2 h 45 min |
| 5 | 60 min | 3 h 45 min |

## Consecuencias

- El broker activa el trabajo normal. PostgreSQL se usa para persistir, reclamar y cerrar tareas.
- Una caída entre el commit y la publicación, o una pérdida posterior a la confirmación del
  broker, puede demorar el procesamiento hasta el barrido. Si el recibo ya venció, cerrar la
  tarea sin invalidar el destino.
- La aceptación de Expo y el registro local no son atómicos. Una caída entre ambos puede dejar
  un ticket sin registrar. El mecanismo de recibos no vuelve a enviar la notificación original.
- Los contratos internos y la cobertura del flujo se detallan en el
  [plan de SCRUM-394](../plans/expo-device-not-registered-receipts.md).

[TTL en LavinMQ](https://lavinmq.com/documentation/ttl) ·
[Recibos de Expo](https://docs.expo.dev/push-notifications/sending-notifications/#push-receipts)
