"""Arma la tabla por tramo de tiempo de una corrida de k6 guardada con --out csv.

Para cada ventana muestra cuántos usuarios había, cuántos pedidos por segundo atendió la app, la
latencia p95 de HTTP y del ack de los mensajes y el porcentaje de errores. Es lo que muestra en qué
punto la app empieza a degradarse (sube la latencia) y en cuál se satura (suben los errores o deja
de crecer la cantidad de pedidos por segundo aunque haya más usuarios).

Uso: python3 analizar.py resultados/estres-XXXX.csv [segundos_por_ventana]
"""

import csv
import sys
from collections import defaultdict


def p95(values: list[float]) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, int(len(ordered) * 0.95))]


def fmt(ms: float | None) -> str:
    if ms is None:
        return "-"
    return f"{ms / 1000:.2f} s" if ms >= 1000 else f"{ms:.0f} ms"


def main() -> None:
    path = sys.argv[1]
    window = int(sys.argv[2]) if len(sys.argv) > 2 else 15
    buckets: dict[int, dict] = defaultdict(
        lambda: {"vus": 0, "reqs": 0, "errors": 0, "http": [], "ack": []}
    )
    start = None
    with open(path, newline="") as file:
        for row in csv.DictReader(file):
            ts = int(row["timestamp"])
            start = ts if start is None else min(start, ts)
            bucket = buckets[ts // window]
            metric, value = row["metric_name"], float(row["metric_value"])
            if metric == "vus":
                bucket["vus"] = max(bucket["vus"], int(value))
            elif metric == "http_req_duration":
                bucket["http"].append(value)
                bucket["reqs"] += 1
                status = row.get("status") or "0"
                if not status.isdigit() or int(status) >= 400 or int(status) == 0:
                    bucket["errors"] += 1
            elif metric == "mensaje_ack":
                bucket["ack"].append(value)

    print(
        f"{'desde':>6} {'usuarios':>8} {'pedidos/s':>9} "
        f"{'p95 HTTP':>9} {'p95 ack':>9} {'errores':>8}"
    )
    for key in sorted(buckets):
        bucket = buckets[key]
        offset = key * window - start
        errors = 100 * bucket["errors"] / bucket["reqs"] if bucket["reqs"] else 0
        print(
            f"{offset:>5}s {bucket['vus']:>8} {bucket['reqs'] / window:>9.1f} "
            f"{fmt(p95(bucket['http'])):>9} {fmt(p95(bucket['ack'])):>9} {errors:>7.1f}%"
        )


if __name__ == "__main__":
    main()
