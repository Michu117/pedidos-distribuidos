#!/usr/bin/env python3
"""
Prueba 8 - Idempotencia: 20 compras, cada una enviada dos veces. Espera 0 duplicados.
Mide M4 (pedidos duplicados).
Uso: python3 pruebas/idempotencia.py <escenario> [url_gateway]
Escribe: pruebas/resultados/idempotencia_<escenario>_<fecha>.csv
"""
import csv
import datetime
import json
import subprocess
import sys
import urllib.request
import urllib.error

RESULTADOS = "pruebas/resultados"
PRUEBA = "P8"


def commit_actual():
    try:
        return subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], text=True).strip()
    except Exception:
        return "desconocido"


def fecha_hora():
    return datetime.datetime.now().strftime("%Y%m%d-%H%M%S")


def http_post(url, ruta, cuerpo, clave_idempotencia):
    datos = json.dumps(cuerpo).encode("utf-8")
    req = urllib.request.Request(
        url + "/api" + ruta,
        data=datos,
        headers={"Content-Type": "application/json", "Idempotency-Key": clave_idempotencia},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=10) as resp:
        return json.loads(resp.read().decode("utf-8"))


def http_get(url, ruta):
    req = urllib.request.Request(url + "/api" + ruta, headers={"Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=10) as resp:
        return json.loads(resp.read().decode("utf-8"))


def main():
    if len(sys.argv) < 2:
        print("Uso: python3 pruebas/idempotencia.py <escenario> [url_gateway]")
        sys.exit(1)
    escenario = sys.argv[1]
    url = sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8080"
    commit = commit_actual()

    import os
    os.makedirs(RESULTADOS, exist_ok=True)
    archivo = f"{RESULTADOS}/{PRUEBA}_{escenario}_{fecha_hora()}.csv"

    filas = []
    duplicados = 0

    for i in range(20):
        items = [{"productoId": (i % 5) + 1, "cantidad": 1}]
        metodo = "tarjeta-ok"
        clave = f"idem-{escenario}-{i}"

        # Primera envío
        r1 = http_post(url, "/pedidos", {"items": items, "metodo": metodo}, clave)
        pid1 = r1.get("pedidoId")

        # Segunda envío con la misma clave de idempotencia
        r2 = http_post(url, "/pedidos", {"items": items, "metodo": metodo}, clave)
        pid2 = r2.get("pedidoId")

        # Consultar el pedido para ver si es el mismo (no duplicado)
        p = http_get(url, f"/pedidos/{pid1}")

        if pid1 != pid2:
            duplicados += 1
        elif p and p.get("estado") in ("CONFIRMADO", "RECHAZADO"):
            pass  # correcto, mismo pedido
        else:
            duplicados += 1  # no llegó a final

        filas.append([PRUEBA, i + 1, escenario, commit, "M4", "1" if pid1 == pid2 else "0", "pedido", "1", "si" if pid1 == pid2 else "no"])

    # Métrica agregada: porcentaje de pedidos sin duplicar
    total = 20
    sin_duplicados = total - duplicados
    m4 = 0 if duplicados > 0 else 100  # esperado: 0 duplicados => 100% ok

    filas.append([PRUEBA, "agregado", escenario, commit, "M4-duplicados", str(duplicados), "pedidos", "0", "si" if duplicados == 0 else "no"])
    filas.append([PRUEBA, "agregado", escenario, commit, "M4-pedidos-unicos", str(sin_duplicados), "pedidos", str(total), "si" if sin_duplicados == total else "no"])

    with open(archivo, "w", newline="") as f:
        escritor = csv.writer(f)
        escritor.writerow(["prueba", "repeticion", "escenario", "commit", "metrica", "valor", "unidad", "esperado", "ok"])
        escritor.writerows(filas)
    print(f"Duplicados: {duplicados} de {total}. Resultados escritos en {archivo}")


if __name__ == "__main__":
    main()
