# Resultados de QA

Acá quedan las salidas de las pruebas de `qa-environment`. Cada corrida escribe normalmente:

- un `.txt` con la tabla legible que también se imprime en la terminal;
- un `.json` con el resumen numérico, que es el que usa `qa.sh comparar`.

Las fechas de los archivos de mensajería están en UTC; las de las comparaciones, en hora local.

## Estructura general

```text
resultados/
├── README.md
├── benchmark-mensajes/
│   └── fase30-con-separacion/
├── carga/
├── estres/
│   └── con-push-roto/
├── escala/
└── cache/
```

Los comandos de `qa.sh` escriben las corridas nuevas en la raíz de `resultados/`. Después de
revisarlas, se mueven a la carpeta de la prueba correspondiente.

## Benchmark de mensajería

La corrida final está archivada en `benchmark-mensajes/fase30-con-separacion/`. El resumen con los
resultados y las conclusiones está en
[`benchmark-mensajes/fase30-con-separacion/RESUMEN.md`](benchmark-mensajes/fase30-con-separacion/RESUMEN.md).

### Archivos

```text
benchmark-mensajes/
└── fase30-con-separacion/
    ├── RESUMEN.md
    ├── mensajes-1-replicas-<fecha>.txt
    ├── mensajes-1-replicas-<fecha>.json
    ├── mensajes-2-replicas-<fecha>.txt
    ├── mensajes-2-replicas-<fecha>.json
    ├── mensajes-3-replicas-<fecha>.txt
    ├── mensajes-3-replicas-<fecha>.json
    └── replicas-<fecha>.txt
```

Las corridas anteriores se descartaron porque no eran comparables:

- las de 12 s tenían las fases solapadas durante los 5 s de gracia;
- la de 30 s con 1 réplica también se hizo antes de separar las fases;
- los dos intentos con backlog/abortados (una corrida de 1 réplica con 72.9% de mensajes confirmados
  y una de 2 réplicas que no llegó a enviar en la fase de 500).

Las corridas de 12 s y la de 30 s con solapamiento quedan en el historial de git; los dos intentos con
backlog/abortados se descartaron directamente. Ninguna se usa para las conclusiones.

### Nombres de archivo

```text
mensajes-<N>-replicas-<fecha-UTC>.txt
mensajes-<N>-replicas-<fecha-UTC>.json
replicas-<fecha-local>.txt
```

- `N` es la cantidad de réplicas de messaging-service.
- El `.txt` tiene la tabla por fase.
- El `.json` tiene `replicas`, `fase_s`, `intervalo_s` y `fases`, con los valores de cada nivel.
- `replicas-*.txt` es la tabla que genera `bash qa.sh comparar` con la última corrida de cada
  cantidad de réplicas.

### Qué mide cada fila

| Fila | Qué significa |
| --- | --- |
| Personas por canal | Cuántos usuarios del nivel caen en cada canal. Con 50 usuarios son 5; con 100 y 500, 10. |
| Conexiones fallidas | Porcentaje de WebSockets que no llegaron a abrir. |
| Conexiones cortadas | Porcentaje de conexiones que cerró el servidor antes de tiempo. |
| Conexión -> ready (p95) | Tiempo hasta que el WebSocket queda listo. |
| Mensajes enviados | Mensajes que los usuarios intentaron mandar en la fase. |
| Mensajes confirmados | Porcentaje de esos mensajes que recibieron `ack`. |
| Ack: mediana / p95 / p99 | Tiempo entre enviar un mensaje y recibir su confirmación. |
| Llega a otro: mediana / p95 | Tiempo entre el envío y la recepción por otro miembro del canal. |
| Entregas a otros | Cantidad de entregas observadas. En un canal de 10 personas debería haber ~9 por mensaje; en uno de 5, ~4. |

Si en la fase de 50 ves ~6 entregas por mensaje y en la de 100 ~11, las fases se están pisando. Con
el código corregido, 50 da ~4 y 100/500 ~9.

### Cómo reproducir

```bash
cd qa-environment
USERS=500 bash qa.sh reset          # una vez: compila, levanta y siembra 500 usuarios
bash qa.sh monitoreo                # opcional: Grafana en http://localhost:3000

NIVELES=50,100,500 FASE=30 bash qa.sh mensajes 1
NIVELES=50,100,500 FASE=30 bash qa.sh mensajes 2
NIVELES=50,100,500 FASE=30 bash qa.sh mensajes 3
bash qa.sh comparar
```

`FASE=30` es la recomendación para comparar: deja más tiempo de régimen después de la conexión. Los
valores por defecto (`FASE=12`) son para una demo más corta. Cada fase queda separada por 5 s de
gracia para los `ack` y 3 s de margen para cerrar los sockets; por eso una corrida con `FASE=30` dura
alrededor de 2 minutos.

`comparar` siempre toma la última corrida de cada cantidad de réplicas que esté en la raíz de
`resultados/`. Por eso las corridas nuevas se dejan ahí hasta comparar y después se archivan en
`benchmark-mensajes/fase30-con-separacion/`.

### Limitaciones a tener en cuenta

- El benchmark es **end-to-end**: incluye gateway, autorización contra servers-service, RabbitMQ,
  PostgreSQL y el balanceador. Agregar réplicas de messaging no escala esos componentes.
- Con `CHANNEL_ACCESS_CACHE_ENABLED=false` (el default), cada envío consulta a servers-service. Si
  ese servicio se satura, el `p95` no mejora aunque agregues réplicas. Para aislarlo, probá
  `QA_CACHE=true` en cada comando `mensajes` y compará.
- El panel de CPU por servicio de Grafana puede estar vacío porque cAdvisor con Docker 29 solo ve el
  cgroup raíz. Para diagnosticar CPU usá `bash qa.sh stats`.
- La carga de la máquina afecta las mediciones: cerrá Chrome/IDE, dejá la notebook enchufada y no
  corras las tres pruebas en paralelo.

## Otras pruebas

| Carpeta | Comando | Qué miden |
| --- | --- | --- |
| `carga/` | `bash qa.sh carga` | Carga de navegación y chat con VUs fijos. |
| `estres/` | `bash qa.sh estres` | Stress por escalones, tablas por tramo y corridas históricas. |
| `escala/` | `bash qa.sh escala N` | Stress con N réplicas de messaging. |
| `cache/` | `bash qa.sh cache` | Caché de permisos apagada y prendida. |
| `estres/con-push-roto/` | — | Corridas históricas con el push roto; no son comparables con el estado actual. |
