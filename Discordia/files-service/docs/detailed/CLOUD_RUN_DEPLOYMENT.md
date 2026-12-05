# Despliegue de FS en Cloud Run

`bucket-and-image-processor` se ejecuta como servicio autenticado en
`us-central1`. Cloud Build se dispara al actualizar `main` y construye con el
`Dockerfile` de la raíz. La identidad de compilación publica la imagen y
despliega la revisión. La identidad de ejecución accede a GCS, Pub/Sub y las
referencias a secretos configuradas. GitHub Actions ejecuta CI.
Si CI debe condicionar el despliegue automático, configurar sus comprobaciones
como requisitos de merge en `main`.

Con los consumidores habilitados, el servicio debe mantener una instancia mínima
y usar facturación basada en instancias para disponer de CPU fuera de las
peticiones HTTP. La worker pool queda en cero y se conserva para rollback.

## Verificar procesamiento y backlog

1. Confirmar `SUCCESS` en Cloud Build y comprobar que la revisión desplegada
   está lista y recibe tráfico. Con una identidad autorizada, comprobar `200`
   en `/livez` y `/readyz`. Comprobar `403` en `/livez` sin autenticación.
2. En un entorno aislado con los flujos habilitados, finalizar una carga de
   prueba en GCS y publicar un comando válido de baja con otro `upload_id`.
   Mantener el servicio sin peticiones HTTP de prueba durante el procesamiento.
   Correlacionar por `upload_id` la admisión Pub/Sub, la validación, la baja y la
   publicación de los resultados. En PostgreSQL comprobar las tareas
   `COMPLETED` y los eventos outbox `SENT`. El log de arranque del suscriptor
   acredita que inició. La entrega y su procesamiento se verifican por separado.
3. Comparar antes y después la cantidad de mensajes sin ACK y la edad del más
   antiguo en Pub/Sub, los mensajes listos y sin ACK en la cola de bajas de
   LavinMQ, y el trabajo vencido en `worker_task` y los eventos `PENDING` en
   `outbox`. Confirmar que vuelve a procesarse el trabajo acumulado. Revisar
   errores recurrentes, tareas `EXHAUSTED` y alertas de publicación del outbox por separado.
   Registrar revisión, intervalo y resultados agregados, sin cuerpos ni secretos.

Ver [diagnóstico de FS](LOGGING.md#diagnóstico-de-una-carga) y
[métricas de backlog de Pub/Sub](https://docs.cloud.google.com/pubsub/docs/monitoring#monitor_message_backlog).

## Rollback a la worker pool

1. Pausar el trigger de Cloud Build durante el rollback, si está activo, y
   comprobar si hay un despliegue en curso antes de cambiar el escalado.
2. Poner el servicio en escalado manual a cero y confirmar que ya no quedan
   instancias activas. Revisar los tags de tráfico, que pueden mantener
   revisiones accesibles. El endpoint HTTP queda fuera de servicio durante el
   rollback.
3. Restaurar una instancia en la worker pool con la última revisión operativa y
   las mismas dependencias externas. PostgreSQL conserva inbox, outbox y tareas.
   Repetir la comprobación de procesamiento y backlog en la pool. Los reclamos
   que dejó una instancia detenida se recuperan al vencer su reserva.

Para volver al servicio, confirmar primero que la pool llegó a cero. Restaurar
el escalado del servicio con una instancia mínima y facturación basada en
instancias, repetir las verificaciones y reactivar el trigger.

[Escalado del servicio](https://docs.cloud.google.com/run/docs/configuring/services/manual-scaling) ·
[Escalado de la worker pool](https://docs.cloud.google.com/run/docs/configuring/workerpools/manual-scaling)
