"""Junta los CSV de pruebas/resultados/ en RESUMEN.md: mediana, minimo y maximo de cada metrica."""
import csv
import re
import statistics
import sys
from collections import defaultdict

from comun import COLUMNAS, RESULTADOS


def natural(metrica):
    """M2 antes que M10."""
    letras, numero, resto = re.match(r"(\D*)(\d*)(.*)", metrica).groups()
    return (letras, int(numero or 0), resto)


def cifra(n):
    return f"{n:.2f}".rstrip("0").rstrip(".")


def leer(carpeta):
    grupos = defaultdict(list)
    for ruta in sorted(carpeta.rglob("*.csv")):
        with ruta.open(encoding="utf-8", newline="") as f:
            lector = csv.DictReader(f)
            if lector.fieldnames != COLUMNAS:
                sys.exit(f"{ruta.name}: la cabecera debe ser {','.join(COLUMNAS)}")
            for n, fila in enumerate(lector, 2):
                try:
                    valor = float(fila["valor"])
                except (TypeError, ValueError):
                    sys.exit(f"{ruta.name}, linea {n}: '{fila['valor']}' no es un numero")
                grupos[fila["metrica"], fila["prueba"], fila["escenario"], fila["unidad"]].append((valor, fila))
    return grupos


def tabla(grupos):
    lineas = ["# Resumen de resultados", "",
              "Lo genera `python3 pruebas/resumen.py` a partir de los CSV de `una-pc/`, `tailscale/` y `router/`. No se edita a mano.", "",
              "| Métrica | Prueba | Escenario | Casos | Mediana | Mínimo | Máximo | Unidad | Esperado | Cumplen | Commit |",
              "|---|---|---|---:|---:|---:|---:|---|---|---:|---|"]
    for clave in sorted(grupos, key=lambda c: (natural(c[0]), natural(c[1]), c[2:])):
        metrica, prueba, escenario, unidad = clave
        valores = [v for v, _ in grupos[clave]]
        filas = [f for _, f in grupos[clave]]
        unir = lambda campo: ", ".join(dict.fromkeys(f[campo] for f in filas if f[campo]))
        lineas.append("| " + " | ".join([
            metrica, prueba, escenario, str(len(valores)), cifra(statistics.median(valores)), cifra(min(valores)),
            cifra(max(valores)), unidad, unir("esperado"),
            f"{sum(f['ok'] == 'si' for f in filas)} de {len(filas)}" if unir("esperado") else "", unir("commit")]) + " |")
    return "\n".join(lineas) + "\n"


if __name__ == "__main__":
    grupos = leer(RESULTADOS)
    if not grupos:
        sys.exit("No hay CSV en pruebas/resultados: ejecuta primero las pruebas")
    (RESULTADOS / "RESUMEN.md").write_text(tabla(grupos), encoding="utf-8")
    print(f"RESUMEN.md con {len(grupos)} filas")
