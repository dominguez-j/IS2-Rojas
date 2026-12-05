# ADR 0007: Ejecutar Notifications Service como Cloud Run Service

- Estado: aceptado, despliegue pendiente.
- Reemplaza la decisión de despliegue del [ADR 0003](0003-cloud-run-worker-pool.md).

## Contexto

NS necesita rutas HTTP para el registro de instalaciones y probes consultables por
operadores. El Worker Pool sigue siendo el despliegue anterior durante la migración.
El consumidor de correo necesita CPU y una instancia activa incluso sin tráfico HTTP.

## Decisión

Un Cloud Run Service ejecuta Uvicorn y FastStream en el mismo proceso, con el ciclo
de vida ASGI actual. El contenedor escucha en `0.0.0.0:$PORT`. Las rutas HTTP futuras
se incorporan a esta superficie y conservan sus propios contratos de autenticación.

Usar facturación por instancia y un mínimo de una instancia. Empezar con un máximo
de una instancia y revisar capacidad antes de aumentarlo. Restringir la invocación
con IAM. Gateway podrá invocar NS para rutas de negocio cuando exista ese contrato.
Los probes se consultan directamente con una identidad operativa autorizada.

Configurar startup y readiness con `/internal/readyz`, y liveness con
`/internal/livez`. Readiness comprueba LavinMQ y PostgreSQL con un presupuesto
común de dos segundos. Liveness comprueba que el proceso responde. Cloud Run
puede retirar tráfico HTTP al fallar readiness mientras el consumidor sigue sujeto
al ciclo de vida de FastStream. [Probes de Cloud Run](https://docs.cloud.google.com/run/docs/configuring/healthchecks)

Las revisiones nuevas toman un bloqueo transaccional de PostgreSQL antes del DDL.
El bloqueo se libera al terminar la transacción, incluso si la migración falla.
El Worker Pool anterior no toma ese bloqueo. Coordinar el corte para evitar que
ambos arranquen migraciones en paralelo. [Bloqueos de PostgreSQL](https://www.postgresql.org/docs/18/explicit-locking.html)

## Consecuencias

- El Service tiene una URL consultable y costo de cómputo continuo.
- La creación inicial, la configuración de IAM y la retención del Worker Pool se
  ejecutan siguiendo el [procedimiento de despliegue](../cloud-run-service.md).
- El despliegue continuo se administra desde Google Cloud para los pushes a `main`.
  La configuración de ejecución se administra en Cloud Run.
- La validación en el entorno desplegado y la transición de producción quedan
  registradas en el [plan](../plans/plan-notificaciones-push.md).
