#!/usr/bin/env bash
# Entorno QA local para pruebas de carga. Desde la raíz de qa-environment:
#   bash qa.sh fuentes   -> trae origin/main de cada servicio a src/ (no toca tus ramas)
#   bash qa.sh up        -> compila y levanta el entorno, y espera a que responda
#   bash qa.sh seed      -> carga datos de prueba (USERS, SERVERS, CHANNELS, MESSAGES)
#   bash qa.sh reset     -> borra las bases, levanta de nuevo y vuelve a sembrar
#   bash qa.sh carga     -> prueba de carga (NAV_VUS, CHAT_VUS, DURACION con -e VAR=valor)
#   bash qa.sh estres    -> prueba de stress por escalones + tabla por tramo de tiempo
#   bash qa.sh escala 1 2 3 -> repite el stress con 1, 2 y 3 réplicas de messaging-service
#   bash qa.sh mensajes 1 -> benchmark de mensajería (~1 min) con 1 réplica de messaging (o 2, 3...)
#   bash qa.sh comparar  -> tabla con la última corrida de `mensajes` de cada cantidad de réplicas
#   bash qa.sh cache     -> caché de permisos: primer mensaje vs siguientes y cambio de permisos
#   bash qa.sh k6 <script.js> [args de k6]  -> corre un script de qa/k6 dentro de la red del entorno
#   bash qa.sh stats     -> CPU y memoria de cada contenedor en vivo
#   bash qa.sh monitoreo -> tablero de Grafana en vivo en http://localhost:3000
#   bash qa.sh logs [servicio]
#   bash qa.sh down      -> baja todo (agregá -v para borrar las bases)
#   bash qa.sh limpiar   -> baja todo, borra las bases y los worktrees de src/
set -euo pipefail
cd "$(dirname "$0")"
COMPOSE=(docker compose -f docker-compose.qa.yml)
REPOS=(api-gateway-java user-service server-service messaging-service)
# Carpeta donde están clonados los repos de los servicios: por defecto, la que contiene a
# qa-environment (todos los repos clonados uno al lado del otro).
REPOS_DIR=${REPOS_DIR:-..}
K6_IMAGE=grafana/k6:0.57.0
NETWORK=discordia-qa_default

# Cada servicio se compila desde un worktree en origin/main: un `git worktree` comparte el repo pero
# tiene su propio checkout, así la rama en la que estés trabajando no cambia.
# Clon local de cada servicio. En GitHub el gateway se llama api-gateway, pero puede estar clonado
# como api-gateway-java: se aceptan los dos nombres.
clon() {
  local repo=$1
  if [[ $repo == api-gateway-java && ! -d $REPOS_DIR/$repo && -d $REPOS_DIR/api-gateway ]]; then
    echo "$REPOS_DIR/api-gateway"
  else
    echo "$REPOS_DIR/$repo"
  fi
}

fuentes() {
  mkdir -p src
  for repo in "${REPOS[@]}"; do
    local origen
    origen=$(clon "$repo")
    [[ -d $origen/.git ]] || { echo "No encuentro el repo $repo en $REPOS_DIR (usá REPOS_DIR=...)" >&2; exit 1; }
    git -C "$origen" fetch -q origin main
    if [[ -d src/$repo ]]; then
      git -C "src/$repo" checkout -q --detach origin/main
    else
      git -C "$origen" worktree add -q --detach "$PWD/src/$repo" origin/main
    fi
    echo "$repo -> $(git -C "src/$repo" log -1 --format='%h %s')"
  done
}

wait_ready() {
  echo "Esperando a que el gateway llegue a users-service (tarda un par de minutos)..."
  for _ in $(seq 90); do
    # 400 = el login llegó a users-service y rechazó las credenciales: la cadena entera responde.
    code=$(curl -s -o /dev/null -w '%{http_code}' -X POST http://localhost:8080/api/v1/auth/login \
      -H 'Content-Type: application/json' -d '{"identifier":"nadie@qa.test","password":"x1"}' || true)
    if [[ $code == 400 ]]; then
      echo "Entorno QA listo en http://localhost:8080"
      return 0
    fi
    sleep 5
  done
  echo "El entorno no respondió a tiempo; mirá: bash qa.sh logs" >&2
  return 1
}

run_k6() {
  local script=$1
  shift
  mkdir -p resultados
  # Con el monitoreo prendido, k6 además manda sus métricas a Prometheus para verlas en Grafana.
  local salida=()
  if [[ -n $("${COMPOSE[@]}" --profile monitoreo ps -q prometheus 2>/dev/null) ]]; then
    salida=(-o experimental-prometheus-rw)
  fi
  docker run --rm -i --network "$NETWORK" --user "$(id -u):$(id -g)" \
    -v "$PWD/k6:/scripts:ro" -v "$PWD/resultados:/resultados" \
    -e USERS -e SERVERS -e CHANNELS -e SERVERS_PER_USER -e MESSAGES \
    -e K6_PROMETHEUS_RW_SERVER_URL=http://prometheus:9090/api/v1/write \
    -e K6_PROMETHEUS_RW_TREND_AS_NATIVE_HISTOGRAM=true -e K6_PROMETHEUS_RW_PUSH_INTERVAL=1s \
    "$K6_IMAGE" run "${salida[@]}" "$@" "/scripts/$script"
}

# Cambia la cantidad de réplicas de messaging-service sin reiniciar el gateway, que tarda en arrancar:
# espera a que cada réplica termine de arrancar y recarga nginx para que reparta entre todas.
escalar_messaging() {
  local replicas=$1
  QA_MESSAGING_REPLICAS=$replicas "${COMPOSE[@]}" up -d messaging-service >/dev/null 2>&1
  echo "Esperando a que arranquen las $replicas réplica(s) de messaging-service..."
  for _ in $(seq 60); do
    local listas=0 total=0
    for id in $("${COMPOSE[@]}" ps -q messaging-service); do
      total=$((total + 1))
      docker logs "$id" 2>&1 | grep "Application startup complete" >/dev/null && listas=$((listas + 1))
    done
    if [[ $total == "$replicas" && $listas == "$replicas" ]]; then
      "${COMPOSE[@]}" exec -T messaging-lb nginx -s reload >/dev/null 2>&1
      sleep 2
      echo "messaging-service con $replicas réplica(s)"
      return 0
    fi
    sleep 2
  done
  echo "messaging-service no arrancó con $replicas réplica(s); mirá: bash qa.sh logs messaging-service" >&2
  return 1
}

# Corre el benchmark de mensajería con las réplicas que haya levantadas.
benchmark_mensajes() {
  local niveles=$1 replicas
  replicas=$("${COMPOSE[@]}" ps -q messaging-service | wc -l)
  local extra=(-e "NIVELES=$niveles" -e "REPLICAS=$replicas")
  [[ -n ${FASE:-} ]] && extra+=(-e "FASE=$FASE")
  [[ -n ${INTERVALO:-} ]] && extra+=(-e "INTERVALO=$INTERVALO")
  [[ -n ${ENTRADA:-} ]] && extra+=(-e "ENTRADA=$ENTRADA")
  run_k6 mensajes.js --quiet "${extra[@]}"
}

case "${1:-}" in
  fuentes)
    fuentes
    ;;
  up)
    [[ -d src ]] || fuentes
    "${COMPOSE[@]}" up -d --build
    wait_ready
    ;;
  seed)
    run_k6 seed.js
    ;;
  reset)
    "${COMPOSE[@]}" down -v
    [[ -d src ]] || fuentes
    "${COMPOSE[@]}" up -d --build
    wait_ready
    run_k6 seed.js
    ;;
  k6)
    shift
    run_k6 "$@"
    ;;
  carga)
    shift
    run_k6 carga.js "$@"
    ;;
  estres)
    shift
    csv="estres-$(date +%Y%m%d-%H%M%S).csv"
    # La prueba corta sola si se satura: el `|| true` deja que igual se arme la tabla.
    run_k6 estres.js --out "csv=/resultados/$csv" "$@" || true
    echo
    echo "Evolución por tramo de tiempo:"
    python3 analizar.py "resultados/$csv" | tee "resultados/${csv%.csv}-tramos.txt"
    ;;
  escala)
    # Repite el stress con distintas cantidades de réplicas de messaging-service, por ejemplo
    # `bash qa.sh escala 1 2 3`, para medir cuánto mejora al agregar instancias.
    shift
    for replicas in "$@"; do
      echo "===== messaging-service con $replicas réplica(s) ====="
      QA_MESSAGING_REPLICAS=$replicas "${COMPOSE[@]}" up -d messaging-service >/dev/null
      # nginx resuelve las réplicas al arrancar y el gateway mantiene conexiones abiertas.
      "${COMPOSE[@]}" restart messaging-lb gateway >/dev/null
      wait_ready
      QA_MESSAGING_REPLICAS=$replicas bash "$0" estres --quiet 2>&1 \
        | tee "resultados/escala-${replicas}-replicas.txt" | sed -n '/Evolución/,$p'
    done
    ;;
  mensajes)
    # Benchmark de mensajería en vivo (~1 min con FASE=12): 50, 100 y 500 usuarios chateando, con la
    # cantidad de réplicas de messaging-service que se pase (`bash qa.sh mensajes 3`; sin número, las
    # que haya). Las fases se separan para que no se mezclen las métricas.
    # NIVELES, FASE, INTERVALO y ENTRADA cambian los niveles y los tiempos (ver k6/mensajes.js).
    shift
    [[ -z ${1:-} ]] || escalar_messaging "$1"
    benchmark_mensajes "${NIVELES:-50,100,500}"
    ;;
  comparar)
    # Junta la última corrida de `mensajes` de cada cantidad de réplicas en una sola tabla.
    archivos=()
    for replicas in 1 2 3 4 5 6; do
      ultimo=$(ls -t resultados/mensajes-"$replicas"-replicas-*.json 2>/dev/null | head -1 || true)
      [[ -z $ultimo ]] || archivos+=("$ultimo")
    done
    [[ ${#archivos[@]} -gt 0 ]] || { echo "Todavía no hay corridas: bash qa.sh mensajes 1" >&2; exit 1; }
    python3 comparar_replicas.py "${archivos[@]}" | tee "resultados/replicas-$(date +%Y%m%d-%H%M%S).txt"
    ;;
  cache)
    shift
    # La misma prueba sin caché y con caché de permisos en messaging-service, para comparar.
    for cache in false true; do
      echo "===== messaging-service con la caché de permisos en $cache ====="
      QA_CACHE=$cache "${COMPOSE[@]}" up -d messaging-service >/dev/null
      "${COMPOSE[@]}" restart messaging-lb gateway >/dev/null
      wait_ready
      # Vacía la caché para que el primer mensaje se mida en frío.
      "${COMPOSE[@]}" exec -T redis redis-cli EVAL \
        "for _, k in ipairs(redis.call('KEYS', ARGV[1])) do redis.call('DEL', k) end return 1" \
        0 'messaging:auth:*' >/dev/null
      run_k6 cache.js -e CACHE="$cache" "$@"
    done
    ;;
  stats)
    docker stats $("${COMPOSE[@]}" ps -q)
    ;;
  monitoreo)
    # Grafana con las métricas de k6 y la CPU y memoria de cada contenedor, en vivo.
    "${COMPOSE[@]}" --profile monitoreo up -d prometheus cadvisor grafana
    echo "Tablero en vivo: http://localhost:3000 (las pruebas que corras ahora se ven ahí)"
    ;;
  logs)
    shift
    "${COMPOSE[@]}" logs -f "$@"
    ;;
  down)
    shift
    "${COMPOSE[@]}" --profile monitoreo down "$@"
    ;;
  limpiar)
    "${COMPOSE[@]}" --profile monitoreo down -v
    for repo in "${REPOS[@]}"; do
      [[ -d src/$repo ]] && git -C "$(clon "$repo")" worktree remove --force "$PWD/src/$repo"
    done
    rmdir src 2>/dev/null || true
    ;;
  *)
    sed -n 2,18p "$0"
    exit 1
    ;;
esac
