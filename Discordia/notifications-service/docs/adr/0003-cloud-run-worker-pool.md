# ADR 0003: Cloud Run Worker Pool para el consumidor

- Estado: reemplazada para el despliegue objetivo por el [ADR 0007](0007-cloud-run-service.md).
- Fecha: 2026-09-26

Nota posterior: [ADR 0004](0004-lavinmq-cloudamqp.md) identifica a CloudAMQP/LavinMQ como
proveedor y motor concretos. La decisión de Worker Pool y conexión saliente AMQPS no cambia.

## Contexto

El servicio es un consumidor RabbitMQ continuo y pull-based. No recibe solicitudes HTTP de
negocio y no debe depender de tráfico del API Gateway para obtener CPU o iniciar instancias.
RabbitMQ es administrado por un proveedor externo a Google Cloud; Cloud Run solo hospeda el
consumidor y establece una conexión saliente AMQPS hacia ese proveedor.

Un Cloud Run Service escala principalmente alrededor de solicitudes y puede escalar a cero. Un
Cloud Run Job representa trabajo finito. Cloud Run Worker Pools está diseñado para procesos
continuos sin endpoint balanceado e incluye explícitamente consumidores RabbitMQ entre sus casos
de uso.

## Decisión

Desplegar `notifications-service` como Cloud Run Worker Pool, inicialmente con una instancia.
Configurar:

- Startup probe que compruebe inicialización y dependencias críticas.
- Liveness probe que detecte únicamente fallos irrecuperables del proceso.
- Manejo de `SIGTERM` y cierre ordenado del consumidor.
- Secretos mediante Secret Manager.
- Conexión directa por AMQPS si el endpoint externo no exige allowlist.
- Egreso con IP estática mediante VPC y Cloud NAT si el proveedor RabbitMQ exige allowlist.
- Escalado manual inicial y evaluación posterior de CREMA basada en métricas.

Los endpoints de probes no se publican en el API Gateway.

## Consecuencias

- No hay URL pública del servicio ni autoscaling HTTP.
- RabbitMQ continúa siendo operado, monitoreado y respaldado por su proveedor externo; Cloud Run
  no cambia esa responsabilidad.
- Debe mantenerse al menos una instancia, con costo continuo.
- El número de consumidores se controla mediante el número de instancias, concurrencia y
  `prefetch`.
- Worker Pools no ofrece readiness para retirar tráfico; `/internal/readyz` se usa como startup
  probe y señal diagnóstica.
- Si Worker Pools no está disponible, se utilizará temporalmente un Cloud Run Service con
  facturación basada en instancia, mínimo una instancia y máximo acotado.

## Referencias

- [Qué es Cloud Run](https://docs.cloud.google.com/run/docs/overview/what-is-cloud-run)
- [Desplegar Worker Pools](https://docs.cloud.google.com/run/docs/deploy-worker-pools)
- [Health checks de Worker Pools](https://docs.cloud.google.com/run/docs/configuring/workerpools/healthchecks)
