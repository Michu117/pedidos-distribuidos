#!/usr/bin/env python3
"""
C1 - Carga: 100 pedidos con 1, 5 y 20 clientes a la vez.
Mide M2 (pedidos que llegan a estado final) y M3 (tiempo por pedido, totalMs de CONFIRMADO).
Uso: python3 pruebas/carga.py <escenario> [url_gateway]
  escenario: una-pc | tailscale | router
  url_gateway: por defecto http://localhost:8080
Escribe: pruebas/resultados/carga_<escenario>_<fecha>.csv
"""
import csv
import datetime
import json
import subprocess
import sys
import threading
import urllib.request
import urllib.error
from concurrent.futures import ThreadPoolExecutor, as_completed

RESULTADOS = "pruebas/resultados"
PRUEBA = "C1"

productos_ejemplo = [1, 2, 3, 4, 5]
metodos = ["tarjeta-ok", "tarjeta-rechazada", "tarjeta-descuadre"]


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


def monitor_exportar(url, desde=None, hasta=None, correlacion=None):
    ruta = "/api/monitor/exportar"
    params = []
    if desde:
        params.append(f"desde={desde}")
    if hasta:
        params.append(f"hasta={hasta}")
    if correlacion:
        params.append(f"correlacion={correlacion}")
    if params:
        ruta += "?" + "&".join(params)
    req = urllib.request.Request(url + ruta, headers={"Accept": "text/csv"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        return resp.read().decode("utf-8")


def enviar_pedido(url, idx, clave_base):
    items = [{"productoId": productos_ejemplo[idx % len(productos_ejemplo)], "cantidad": 1}]
    metodo = metodos[idx % len(metodos)]
    clave = f"{clave_base}-{idx}"
    resp = http_post(url, "/pedidos", {"items": items, "metodo": metodo}, clave)
    return resp.get("pedidoId"), resp.get("estado")


def esperar_estado_final(url, pedido_id, timeout_s=30):
    """Espera a que el pedido alcance un estado final (CONFIRMADO o RECHAZADO)."""
    import time
    inicio = time.time()
    while time.time() - inicio < timeout_s:
        try:
            p = http_get(url, f"/pedidos/{pedido_id}")
            if p.get("estado") in ("CONFIRMADO", "RECHAZADO"):
                return p
        except Exception:
            pass
        time.sleep(0.5)
    return None


def total_ms_de_confirmado(csv_monitor, pedido_id):
    """Busca en el CSV del monitor la traza CONFIRMADO de este pedido y devuelve totalMs."""
    for linea in csv_monitor.splitlines():
        if "ESTADO_PEDIDO" not in linea:
            continue
        try:
            datos_json = linea.split('"datos":', 1)[1]
            datos = json.loads(datos_json)
            detalle = datos.get("detalle", {})
            if detalle.get("estado") == "CONFIRMADO":
                return detalle.get("totalMs", 0)
        except Exception:
            continue
    return None


def main():
    if len(sys.argv) < 2:
        print("Uso: python3 pruebas/carga.py <escenario> [url_gateway]")
        sys.exit(1)
    escenario = sys.argv[1]
    url = sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8080"
    commit = commit_actual()

    import os
    os.makedirs(RESULTADOS, exist_ok=True)
    archivo = f"{RESULTADOS}/{PRUEBA}_{escenario}_{fecha_hora()}.csv"

    clientes_a_la_vez = [1, 5, 20]
    filas = []

    for clientes in clientes_a_la_vez:
        for rep in range(1, 11):  # 10 repeticiones por regla 2
            # Enviar 100 pedidos con 'clientes' hilos concurrentes
            pedidos_enviados = []
            with ThreadPoolExecutor(max_workers=clientes) as pool:
                futuros = []
                for i in range(100):
                    futuros.append(pool.submit(enviar_pedido, url, i, f"c1-{escenario}-{clientes}-{rep}"))
                for f in as_completed(futuros):
                    pid, estado = f.result()
                    pedidos_enviados.append(pid)

            # Esperar a que todos lleguen a estado final
            finalizados = 0
            tiempos_confirmado = []
            for pid in pedidos_enviados:
                p = esperar_estado_final(url, pid)
                if p and p.get("estado") in ("CONFIRMADO", "RECHAZADO"):
                    finalizados += 1
                    if p.get("estado") == "CONFIRMADO":
                        # Buscar totalMs en el monitor
                        csv_mon = monitor_exportar(url, correlacion=pid)
                        tms = total_ms_de_confirmado(csv_mon, pid)
                        if tms is not None:
                            tiempos_confirmado.append(tms)

            m2 = (finalizados / 100) * 100
            m3_mediana = sorted(tiempos_confirmado)[len(tiempos_confirmado) // 2] if tiempos_confirmado else 0
            m3_p95 = sorted(tiempos_confirmado)[int(len(tiempos_confirmado) * 0.95)] if tiempos_confirmado else 0

            filas.append([PRUEBA, rep, escenario, commit, "M2", f"{m2:.2f}", "porcentaje", "100", "si" if m2 == 100 else "no"])
            filas.append([PRUEBA, rep, escenario, commit, "M3-mediana", str(m3_mediana), "ms", "-", "si"])
            filas.append([PRUEBA, rep, escenario, commit, "M3-p95", str(m3_p95), "ms", "-", "si"])

            print(f"clientes={clientes} rep={rep} M2={m2:.2f}% M3-mediana={m3_mediana}ms M3-p95={m3_p95}ms")

    with open(archivo, "w", newline="") as f:
        escritor = csv.writer(f)
        escritor.writerow(["prueba", "repeticion", "escenario", "commit", "metrica", "valor", "unidad", "esperado", "ok"])
        escritor.writerows(filas)
    print(f"Resultados escritos en {archivo}")


if __name__ == "__main__":
    main()
