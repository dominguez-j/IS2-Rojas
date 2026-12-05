# Entorno QA local

Stack aislado para pruebas de carga, stress y latencia: gateway, users-service, server-service y
messaging-service compilados desde `origin/main`, con Postgres, Redis y RabbitMQ.

## Uso

```bash
cd qa-environment
bash qa.sh up        # compila y levanta (la primera vez tarda varios minutos)
bash qa.sh seed      # carga datos de prueba
bash qa.sh stats     # CPU y memoria en vivo mientras corre una prueba
bash qa.sh down      # baja todo; `down -v` borra las bases
```

`bash qa.sh reset` borra las bases, levanta de nuevo y vuelve a sembrar. `bash qa.sh limpiar` además
borra los worktrees de `src/`.

## Cómo está armado

- **Repos**: se asume que api-gateway, user-service, server-service y messaging-service están
  clonados al lado de este repo (por ejemplo `TP_GRUPAL/qa-environment` y
  `TP_GRUPAL/server-service`). El gateway puede estar clonado como `api-gateway` o
  `api-gateway-java`. Si no, indicar la carpeta con
  `REPOS_DIR=/ruta/a/los/repos bash qa.sh fuentes`.
- **Fuentes**: `qa.sh fuentes` crea un `git worktree` por servicio en `src/<repo>` apuntando a
  `origin/main`. Comparte el repo pero tiene su propio checkout, así no cambia la rama en la que esté
  trabajando cada uno. Volver a correrlo actualiza a lo último de `main`.
- **Recursos fijos**: cada contenedor tiene CPU y memoria limitadas para que los resultados no
  dependan de lo que esté haciendo la máquina. Se ajustan con variables, por ejemplo
  `QA_JAVA_CPUS=2 QA_JAVA_MEM=1g bash qa.sh up`.

  | Variable | Por defecto | Aplica a |
  | --- | --- | --- |
  | `QA_JAVA_CPUS` / `QA_JAVA_MEM` | `1.0` / `768m` | gateway, users-service, server-service |
  | `QA_PYTHON_CPUS` / `QA_PYTHON_MEM` | `0.5` / `512m` | messaging-service |
  | `QA_DB_CPUS` / `QA_DB_MEM` | `0.5` / `512m` | las tres bases |
  | `QA_RABBIT_CPUS` | `1.5` | RabbitMQ |

- **Datos**: `k6/seed.js` registra usuarios `qauser0000`… (contraseña `Password123`), crea
  servidores con canales de texto, une a cada usuario a varios servidores y manda mensajes por
  WebSocket. Se ajusta con `USERS`, `SERVERS`, `CHANNELS`, `SERVERS_PER_USER` y `MESSAGES`, por
  ejemplo `USERS=500 MESSAGES=10000 bash qa.sh seed`. Está pensado para una base recién creada.
- **Tokens**: los scripts de k6 firman sus propios access tokens con el secreto de QA
  (`k6/lib/discordia.js`) en lugar de pasar por el login, limitado a 1 por segundo por IP. Las
  pruebas que quieran medir el login lo llaman explícitamente.
- **Rate limiting**: el gateway mantiene los límites de producción, por usuario (lecturas 20/s,
  escrituras 5/s). Para no medir el límite en vez de la app, las pruebas reparten la carga entre
  muchos usuarios.

## Correr un script de k6

```bash
bash qa.sh k6 <script.js> [opciones de k6]
```

Corre dentro de la red del entorno (el gateway es `http://gateway:8080`). Los archivos que escriba
el script en `/resultados` quedan en `resultados/`.

## Benchmark de mensajería

Pensado para mostrar en vivo cómo escala el chat con la cantidad de usuarios y de réplicas de
messaging-service. Cada corrida dura alrededor de un minuto con los valores por defecto (`FASE=12`);
con `FASE=30`, cerca de dos minutos.

```bash
USERS=500 bash qa.sh reset   # una vez: hacen falta tantos usuarios sembrados como el nivel más alto
bash qa.sh monitoreo         # opcional: tablero en vivo en http://localhost:3000

bash qa.sh mensajes 1        # 1 réplica de messaging: 50 -> 100 -> 500 usuarios
bash qa.sh mensajes 2        # lo mismo con 2 réplicas
bash qa.sh mensajes 3        # lo mismo con 3 réplicas
bash qa.sh comparar          # tabla con la última corrida de cada cantidad de réplicas
```

Cómo es cada corrida (`k6/mensajes.js`):

- Tres fases de 12 s, con 50, 100 y 500 usuarios. Los de cada fase entran escalonados en los primeros
  3 s y cada uno manda un mensaje cada 5 s por WebSocket.
- Las fases no se solapan: después del fin de cada una quedan 5 s de gracia para recibir los ack
  pendientes y 3 s de margen para cerrar los sockets. Así los usuarios de una fase no contaminan las
  entregas de la siguiente.
- Cada canal tiene como mucho 10 personas: con más usuarios hay más canales activos, no canales más
  llenos. Lo único que cambia entre fases es cuánta gente está chateando.
- Mide la conexión, el ack (cuánto tarda en confirmarse el mensaje), cuánto tarda en llegarle a otro
  miembro del canal, el porcentaje de mensajes confirmados y las conexiones que cortó el servidor.
- Al final imprime la tabla por fase y la guarda en `resultados/mensajes-<réplicas>-replicas-<fecha>`.

`NIVELES`, `FASE`, `INTERVALO` y `ENTRADA` cambian los niveles y los tiempos, por ejemplo
`NIVELES=50,200 FASE=20 bash qa.sh mensajes 2`. Para comparar corridas conviene `FASE=30`, que deja
más tiempo de régimen después de la conexión inicial:

```bash
NIVELES=50,100,500 FASE=30 bash qa.sh mensajes 1
```

La organización de los resultados y qué mide cada archivo está en `resultados/README.md`. La última
comparación está resumida en
`resultados/benchmark-mensajes/fase30-con-separacion/RESUMEN.md`.

Para cambiar de réplicas no se reinicia el gateway: se escala messaging-service, se espera a que cada
réplica arranque y se recarga nginx para que reparta entre todas.

**Necesita una máquina con varios núcleos.** Cada réplica tiene su propia media CPU, pero todas
comparten los núcleos de la máquina con el gateway, RabbitMQ, las bases y k6. En una notebook de 4
núcleos la máquina se satura antes que messaging y agregar réplicas no mejora nada: se puede ver en el
tablero, con la CPU total al máximo. Para 500 usuarios con 3 réplicas conviene tener 8 núcleos o más.

## Monitoreo en vivo

```bash
bash qa.sh monitoreo    # Grafana en http://localhost:3000, sin login
```

Levanta Prometheus, cAdvisor y Grafana con el tablero "Discordia QA — en vivo" ya cargado. Mientras
estén arriba, cualquier prueba de `qa.sh` manda sus métricas a Prometheus y el tablero muestra
usuarios conectados, mensajes por segundo, ack p50/p95, mensajes esperando confirmación, latencia
HTTP por endpoint y la CPU de cada servicio como porcentaje de su límite. `qa.sh down` lo baja junto
con el resto.

## Caché de permisos

```bash
bash qa.sh cache
```

Corre `k6/cache.js` dos veces, con la caché de permisos de messaging-service apagada y prendida
(`CHANNEL_ACCESS_CACHE_ENABLED`, que en el servicio viene apagada por defecto). Mide:

- el primer mensaje de cada usuario contra los siguientes y contra uno enviado pasado el TTL de 30 s;
- cuánto tarda en aplicarse un cambio de permisos mientras el usuario sigue escribiendo, y cuántos
  mensajes se aceptan en el medio. Lo prueba sacándole el rol, editando el rol, silenciándolo y
  cambiando el override del rol en un canal. Usa un rol creado para la prueba que se borra al final.

El resto de los comandos levanta messaging-service con la caché apagada; `QA_CACHE=true bash qa.sh up`
la deja prendida.
