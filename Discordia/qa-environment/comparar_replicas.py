"""Compara el benchmark de mensajería entre cantidades de réplicas de messaging-service.

Lo usa `bash qa.sh comparar`: recibe el resumen JSON de la última corrida de `bash qa.sh mensajes N`
de cada cantidad de réplicas y, para cada métrica, pone una fila por cantidad de réplicas y una
columna por nivel de usuarios.

Uso: python3 comparar_replicas.py resultados/mensajes-1-replicas-X.json resultados/mensajes-2-replicas-Y.json
"""

import json
import sys


def fmt(ms: float | None) -> str:
    if ms is None:
        return "-"
    return f"{ms / 1000:.2f} s" if ms >= 1000 else f"{ms:.0f} ms"


def pct(parte: float, total: float) -> str:
    return f"{100 * parte / total:.0f}%" if total else "-"


METRICAS = [
    ("Conexiones cortadas", lambda f: pct(f["cortadas"], f["usuarios"])),
    ("Mensajes confirmados", lambda f: pct(f["confirmados"], f["enviados"])),
    ("Ack: mediana", lambda f: fmt(f["ack"].get("med"))),
    ("Ack: p95", lambda f: fmt(f["ack"].get("p(95)"))),
    ("Llega a otro: p95", lambda f: fmt(f["entrega"].get("p(95)"))),
]


def main() -> None:
    corridas = [json.loads(open(path).read()) for path in sys.argv[1:]]
    if not corridas:
        sys.exit("Faltan los resúmenes de las corridas")
    # Columnas por cantidad de usuarios: una corrida con otros NIVELES deja "-" donde no midió.
    niveles = sorted({f["usuarios"] for c in corridas for f in c["fases"]})
    ancho = 28

    print()
    print("Mensajería según la cantidad de réplicas de messaging-service")
    print()
    print(f"{'':<{ancho}}" + "".join(f"{f'{n} usuarios':>14}" for n in niveles))
    for nombre, valor in METRICAS:
        print(nombre)
        for corrida in corridas:
            etiqueta = f"  {corrida['replicas']} réplica" + ("s" if corrida["replicas"] > 1 else "")
            fases = {f["usuarios"]: f for f in corrida["fases"]}
            celdas = "".join(f"{valor(fases[n]) if n in fases else '-':>14}" for n in niveles)
            print(f"{etiqueta:<{ancho}}{celdas}")
    print()


if __name__ == "__main__":
    main()
