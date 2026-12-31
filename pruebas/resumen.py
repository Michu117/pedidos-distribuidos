#!/usr/bin/env python3
"""
Junta todos los CSV de pruebas/resultados y escribe pruebas/resultados/RESUMEN.md
con la mediana, el mínimo y el máximo de cada métrica por escenario.
Uso: python3 pruebas/resumen.py
"""
import csv
import glob
import os
import statistics

RESULTADOS = "pruebas/resultados"


def leer_csvs():
    filas = []
    for archivo in sorted(glob.glob(f"{RESULTADOS}/*.csv")):
        if os.path.basename(archivo) == "RESUMEN.md":
            continue
        with open(archivo, newline="") as f:
            lector = csv.DictReader(f)
            for fila in lector:
                filas.append(fila)
    return filas


def main():
    filas = leer_csvs()
    if not filas:
        print("No hay archivos de resultados en pruebas/resultados/")
        return

    # Agrupar por (escenario, metrica)
    grupos = {}
    for fila in filas:
        clave = (fila["escenario"], fila["metrica"])
        try:
            valor = float(fila["valor"])
        except (ValueError, KeyError):
            continue
        grupos.setdefault(clave, []).append(valor)

    lineas = [
        "# Resumen de mediciones",
        "",
        "Generado automáticamente desde `pruebas/resultados/*.csv`.",
        "",
        "| Escenario | Métrica | Repeticiones | Mediana | Mínimo | Máximo | Esperado |",
        "|---|---|---|---|---|---|---|",
    ]

    for (escenario, metrica), valores in sorted(grupos.items()):
        n = len(valores)
        mediana = statistics.median(valores)
        minimo = min(valores)
        maximo = max(valores)
        esperado = "-"
        # Buscar el esperado en las filas originales
        for fila in filas:
            if fila["escenario"] == escenario and fila["metrica"] == metrica:
                esperado = fila.get("esperado", "-")
                break
        lineas.append(f"| {escenario} | {metrica} | {n} | {mediana} | {minimo} | {maximo} | {esperado} |")

    lineas.append("")
    lineas.append("De esta tabla se copian los números al informe (sección VII).")

    with open(f"{RESULTADOS}/RESUMEN.md", "w") as f:
        f.write("\n".join(lineas))

    print(f"RESUMEN.md escrito en {RESULTADOS}/RESUMEN.md con {len(grupos)} métricas.")


if __name__ == "__main__":
    main()
