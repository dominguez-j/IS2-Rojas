# Resumen del benchmark de mensajería

Corrida del **2026-12-02** con el benchmark de `qa.sh mensajes` y las fases separadas para que no se
pisen.

## Condiciones

- **Máquina:** 12 vCPU, ~14 GiB de RAM.
- **Entorno:** Docker 29.1.3, Docker Compose 2.40.3.
- **Datos:** 500 usuarios sembrados (`qauser0000`..`qauser0499`), 10 servidores y 5 canales de texto
  por servidor.
- **Comando:** `NIVELES=50,100,500 FASE=30 bash qa.sh mensajes <réplicas>`.
- **Fases:** 30 s por nivel, entrada escalonada en los primeros 3 s, un mensaje cada 5 s por usuario.
- **Separación:** 5 s de gracia para los `ack` y 3 s de margen para cerrar los sockets entre fases.
- **Caché de permisos:** apagada (`CHANNEL_ACCESS_CACHE_ENABLED=false`, el default).

## Comparación

```text
Mensajería según la cantidad de réplicas de messaging-service

                               50 usuarios  100 usuarios  500 usuarios
Conexiones cortadas
  1 réplica                             0%            0%            0%
  2 réplicas                            0%            0%            0%
  3 réplicas                            0%            0%            0%
Mensajes confirmados
  1 réplica                           100%          100%          100%
  2 réplicas                          100%          100%          100%
  3 réplicas                          100%          100%          100%
Ack: mediana
  1 réplica                           9 ms          7 ms        2.64 s
  2 réplicas                          9 ms          7 ms         11 ms
  3 réplicas                          8 ms          8 ms          8 ms
Ack: p95
  1 réplica                          12 ms         12 ms        5.24 s
  2 réplicas                         22 ms         11 ms        1.84 s
  3 réplicas                         12 ms         11 ms        1.25 s
Llega a otro: p95
  1 réplica                          13 ms         13 ms        5.28 s
  2 réplicas                         21 ms         12 ms        2.46 s
  3 réplicas                         13 ms         12 ms        1.62 s
```

### Fase de 500 usuarios

| Métrica | 1 réplica | 2 réplicas | 3 réplicas |
| --- | ---: | ---: | ---: |
| Conexión -> ready (p95) | 30.48 s | 898 ms | 121 ms |
| Ack: mediana | 2.64 s | 11 ms | 8 ms |
| Ack: p95 | 5.24 s | 1.84 s | 1.25 s |
| Llega a otro: mediana | 2.76 s | 13 ms | 10 ms |
| Llega a otro: p95 | 5.28 s | 2.46 s | 1.62 s |
| Mensajes enviados | 2248 | 2839 | 2851 |
| Mensajes confirmados | 100% | 100% | 100% |
| Entregas a otros | 19 122 | 25 400 | 25 405 |

## Lectura

- **No hubo pérdidas:** en las tres configuraciones hubo 0% de conexiones fallidas, 0% de conexiones
  cortadas y 100% de mensajes confirmados.
- **1 réplica satura la conexión con 500 usuarios:** el p95 de conexión es 30.48 s, casi toda la fase
  de 30 s, y el ack mediano sube a 2.64 s. Además envía menos mensajes (2248).
- **2 réplicas cambian el orden de magnitud:** la conexión p95 baja a 898 ms, el ack mediano a 11 ms y
  se envían 2839 mensajes.
- **3 réplicas mejoran todavía más:** conexión p95 121 ms, ack mediano 8 ms, ack p95 1.25 s y entrega
  p95 1.62 s. El throughput queda en 2851 mensajes.
- **En 50 y 100 usuarios no hay diferencias relevantes:** las tres configuraciones tienen ack mediano
  de 7-9 ms y p95 de 11-22 ms. El escalado se nota recién con 500 usuarios.
- **Las entregas por mensaje cierran con lo esperado:** ~3.9 en la fase de 50 (5 personas por canal) y
  ~8.9 en 100/500 (10 personas por canal). Eso confirma que las fases ya no se pisan.

El `p95` de la fase de 500 sigue teniendo cola incluso con 3 réplicas. No todo es messaging: el
benchmark es end-to-end e incluye gateway, autorización contra servers-service, RabbitMQ, PostgreSQL y
el balanceador. Para aislar el costo de permisos se puede repetir con `QA_CACHE=true` en cada
`mensajes` y comparar.

## Alcance

Cada fase incluye la rampa de conexión: los usuarios entran escalonados en los primeros 3 s y el
WebSocket tarda en quedar listo. Por eso el p95 de conexión es parte del resultado y la fase de 500
con 1 réplica está dominada por esa rampa. No es un test de régimen puro; para excluir la conexión
habría que agregar un calentamiento y medir solo la ventana posterior.

## Archivos

- `mensajes-1-replicas-2026-12-02T21-27-05.{txt,json}`
- `mensajes-2-replicas-2026-12-02T21-29-29.{txt,json}`
- `mensajes-3-replicas-2026-12-02T21-31-39.{txt,json}`
- `replicas-20261202-183519.txt` (tabla comparativa)

## Intentos descartados

No se usaron para las conclusiones:

- una primera corrida de 1 réplica donde la fase de 500 quedó con 72.9% de mensajes confirmados;
- una corrida de 2 réplicas que arrancó con mensajes pendientes y no llegó a enviar en la fase de 500.

Se descartaron por backlog/abortos y no se conservan en la carpeta final.
