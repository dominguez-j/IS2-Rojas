# SCRUM-394 — Invalidación a partir de los recibos de Expo

Expo devuelve un ticket cuando acepta un aviso. El recibo posterior indica el
resultado del envío a FCM o APNs. Antes del cambio, NS invalidaba el destino si el
ticket devolvía `DeviceNotRegistered` y dejaba el ID de un ticket aceptado en logs.
Si el rechazo aparecía en el recibo, el destino seguía siendo elegible.

## F1 — Contrato de tickets y recibos

- [x] Propagar el ID del ticket aceptado desde el adaptador de Expo hasta el puerto de envío.
- [x] Consultar recibos por lote con el cliente y los límites de Expo existentes. Distinguir
  aceptación, `DeviceNotRegistered`, otros errores y recibos aún ausentes.
- [x] Probar el contrato HTTP con respuestas sintéticas y conservar la invalidación inmediata.

## F2 — Tarea durable e invalidación

- [x] Registrar los tickets aceptados y la intención inicial de publicación en una misma
  transacción. Guardar entorno, identificador y generación del destino, fecha de elegibilidad,
  vencimiento y presupuesto durable. Evitar duplicar el token y el contenido de la notificación.
- [x] Reclamar tareas elegibles con token y lease recuperable entre réplicas. Consultar
  `getReceipts` fuera de la transacción y aplicar el resultado solo con un reclamo vigente.
- [x] Invalidar únicamente la generación de Expo identificada por el ticket con
  `DeviceNotRegistered`. Confirmar el efecto y retirar el pendiente de forma idempotente.
  Los demás resultados terminales retiran el pendiente. La consulta del recibo no reenvía
  la notificación original.

La fila durable representa también la intención de publicación. Se registra al
completar el envío. Si PostgreSQL no puede guardar el ticket aceptado, NS registra
el fallo y conserva el comportamiento best effort del envío.

## F3 — Despacho diferido y recuperación

NS ya coordina ventanas durables de recuperación para bindings y membresías con
`PermissionWork` y `PostgresPermissionRecovery`. Las ventanas se abren a las 00:00
y 12:00 UTC. Cada tipo de trabajo conserva su corte, cursor y reclamo por entorno.
Expo puede seguir esa cadencia con su propio reclamo y tareas. La tarea de Expo
conserva el vencimiento original de 24 horas. Si el respaldo encuentra una tarea
elegible, la recupera en esa ventana sin sumar otra espera de 15 minutos. Una
tarea vencida se cierra sin consultar al proveedor ni invalidar el destino.

- [x] Versionar el contrato de evento interno en AsyncAPI. Publicar después del commit con
  confirmación de LavinMQ. Usar TTL y DLX para la primera consulta a los 15 minutos. Ante un
  recibo ausente o un error transitorio, multiplicar por 2 la espera anterior con un tope de
  60 minutos. Las esperas son 15, 30, 60, 60 y 60 minutos y el límite es de cinco consultas
  (cuatro reintentos). Conservar el contador en la tarea. Registrar un `WARN` de agotamiento
  cuando el quinto intento termina sin resultado definitivo. La reentrega o republicación de
  un mismo evento no reinicia el contador ni reserva otro intento mientras el reclamo siga vigente.
  Ante un lease vencido, el respaldo recupera como máximo el siguiente intento permitido.
- [x] Integrar el consumidor, los límites de concurrencia y el cierre ordenado con el ciclo de
  vida de NS. Confirmar el evento después de persistir el resultado o el siguiente intento.
- [x] Incorporar el respaldo de Expo a la cadencia de 12 horas. Recuperar publicaciones pendientes,
  eventos perdidos después de una confirmación y tareas abandonadas con lease vencido. Conservar
  el presupuesto, la exclusividad y el vencimiento de cada tarea. Aislar los fallos de Expo del
  trabajo de permisos. Seguir el [ADR 0010](../adr/0010-indirect-self-polling.md).

## F4 — Modularización acotada

- [x] Extraer el bucle común de las ventanas de 12 horas que necesitan permisos y Expo. Usar
  una sola definición de la cadencia y conservar por flujo el reclamo persistente, sus consultas,
  cursores y efectos. Pasar un reloj y una espera controlables para probar arranque, cambio de
  ventana y recuperación. Mantener el comportamiento actual de bindings y membresías con pruebas
  de regresión antes de conectar Expo al módulo compartido.
- [x] Centralizar el cálculo puro de la espera creciente cuando haya usos equivalentes y mantener
  los parámetros y las condiciones de cierre en cada flujo. La política de 15 a 60 minutos y cinco
  consultas corresponde a recibos Expo. Los reintentos de corta duración del worker de permisos y
  el plazo del enlace y los tiempos de correo de recuperación conservan sus políticas vigentes.

Permisos y Expo comparten el cálculo de ventana UTC y la espera de 2 a 10 minutos
cuando un barrido falla. Las pruebas con reloj controlado cubren el arranque, el
cruce de ventana, el límite de la espera y su reinicio cuando vuelve a haber avance.

## F5 — Integración y documentación

- [x] Probar envío aceptado y consulta posterior, recibos ausentes y errores transitorios,
  generación sustituida, destinos multicuenta y legados, concurrencia y recuperación de leases.
- [x] Probar con LavinMQ real la entrega por TTL y DLX, republicaciones, reinicios y pérdida
  después de una confirmación. Verificar el respaldo sin esperar 12 horas usando un reloj
  controlado o intervalos de prueba. Cubrir el quinto intento, el tope de espera, ausencia de
  reintentos después de un resultado terminal y recuperación cerca del vencimiento.
- [x] Ejecutar tests unitarios, de PostgreSQL y de LavinMQ, cobertura y lint. Documentar
  observabilidad y la ventana entre la aceptación de Expo y la persistencia en NS.

La suite de NS pasó 216 pruebas con PostgreSQL 18 y LavinMQ 2.10.3 reales
y 92,41 % de cobertura. Los recibos de Expo se simularon por HTTP. Los 10
casos de Compose se ejecutaron por separado y pasaron con MS en `main`
(`5afa0cb`) y SS y US en `chore/deploy-azure` (`2b12d67` y `1b5a544`).

[Contrato de tickets y recibos de Expo](https://docs.expo.dev/push-notifications/sending-notifications/#push-receipts)
