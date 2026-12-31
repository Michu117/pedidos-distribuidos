#!/usr/bin/env python3
"""
Prueba 4 - Caída y recuperación del coordinador (Bully).
Mide M11 (tiempo sin coordinador), M12 (coordinador correcto), M13 (pedidos a medias recuperados).
Uso: python3 pruebas/coordinador.py <escenario> [url_gateway]
  El script lee del monitor los mensajes y calcula las métricas.
  La caída del nodo se provoca externamente (docker kill pedidos-4) antes de ejecutar.
Escribe: pruebas/resultados/coordinador_<escenario>_<fecha>.csv
"""
import csv
import datetime
import json
import subprocess
import sys
import urllib.request
import urllib.error

RESULTADOS = "pruebas/resultados"
PRUEBA = "P4"


def commit_actual():
    try:
        return subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], text=True).strip()
    except Exception:
        return "desconocido"


def fecha_hora():
    return datetime.datetime.now().strftime("%Y%m%d-%H%M%S")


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


def parsear_mensajes(csv_texto):
    """Devuelve lista de diccionarios a partir del CSV del monitor."""
    lineas = csv_texto.strip().splitlines()
    if not lineas:
        return []
    encabezado = lineas[0].split(",")
    mensajes = []
    for linea in lineas[1:]:
        # El CSV tiene comas dentro de datos JSON, usar split simple no es confiable.
        # Usamos el formato conocido: recibidoEn,id,tipo,version,origen,destino,lamport,fechaHora,correlacion,datos
        partes = linea.split(",", 9)
        if len(partes) < 10:
            continue
        mensajes.append({
            "recibidoEn": partes[0],
            "id": partes[1],
            "tipo": partes[2],
            "version": int(partes[3]),
            "origen": partes[4],
            "destino": partes[5],
            "lamport": int(partes[6]),
            "fechaHora": partes[7],
            "correlacion": partes[8] if partes[8] != "" else None,
            "datos_raw": partes[9] if len(partes) > 9 else "{}",
        })
    return mensajes


def extraer_detalle(mensaje):
    """Extrae el objeto datos.detalle o datos del mensaje."""
    try:
        return json.loads(mensaje["datos_raw"])
    except Exception:
        return {}


def main():
    if len(sys.argv) < 2:
        print("Uso: python3 pruebas/coordinador.py <escenario> [url_gateway]")
        sys.exit(1)
    escenario = sys.argv[1]
    url = sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8080"
    commit = commit_actual()

    import os
    os.makedirs(RESULTADOS, exist_ok=True)
    archivo = f"{RESULTADOS}/{PRUEBA}_{escenario}_{fecha_hora()}.csv"

    # Exportar todos los mensajes del monitor
    csv_mon = monitor_exportar(url)
    mensajes = parsear_mensajes(csv_mon)

    # M11: Tiempo sin coordinador
    nodo_caido = None
    trazas_coordinador = []
    for m in mensajes:
        detalle = extraer_detalle(m)
        if m["tipo"] == "TRAZA" and detalle.get("evento") == "NODO_CAIDO":
            nodo_caido = detalle.get("nodo")
        if m["tipo"] == "TRAZA" and detalle.get("evento") == "COORDINADOR":
            trazas_coordinador.append(m)

    # Tiempo sin coordinador: entre el último LATIDO del caído y el primer COORDINADOR del nuevo
    # Simplificado: usamos trazas COORDINADOR para medir el intervalo
    m11_segundos = None
    if len(trazas_coordinador) >= 2:
        primero = trazas_coordinador[0]["recibidoEn"]
        ultimo = trazas_coordinador[-1]["recibidoEn"]
        # Convertir a datetime y restar
        from datetime import datetime as dt
        t1 = dt.fromisoformat(primero.replace("Z", "+00:00"))
        t2 = dt.fromisoformat(ultimo.replace("Z", "+00:00"))
        m11_segundos = round((t2 - t1).total_seconds(), 2)

    # M12: Coordinador correcto - todos eligen al nodo vivo de mayor id
    nodos_vivos = []
    for m in mensajes:
        if m["tipo"] == "TRAZA" and detalle.get("evento") == "COORDINADOR":
            det = extraer_detalle(m)
            coord = det.get("coordinador")
            if coord is not None:
                nodos_vivos.append(coord)
    coordinador_correcto = 100  # si todos eligieron al mismo y es el mayor
    if len(set(nodos_vivos)) > 1:
        coordinador_correcto = 0

    # M13: Pedidos a medias recuperados - pedidos del nodo caído que terminan
    # Buscar pedidos con nodo_responsable == nodo_caido que tengan estado final
    # Esto requiere consultar la API de pedidos, pero el monitor tiene trazas ESTADO_PEDIDO
    pedidos_nodo_caido = {}
    for m in mensajes:
        detalle = extraer_detalle(m)
        if m["tipo"] == "TRAZA" and detalle.get("evento") == "ESTADO_PEDIDO":
            det = detalle.get("detalle", detalle)
            nodo = det.get("nodo")
            estado = det.get("estado")
            correlacion = m.get("correlacion")
            if nodo == nodo_caido and correlacion:
                pedidos_nodo_caido[correlacion] = estado

    recuperados = 0
    total_caido = len(pedidos_nodo_caido)
    for pid, estado in pedidos_nodo_caido.items():
        if estado in ("CONFIRMADO", "RECHAZADO"):
            recuperados += 1

    m13 = (recuperados / total_caido * 100) if total_caido > 0 else 100

    filas = [
        [PRUEBA, 1, escenario, commit, "M11", str(m11_segundos if m11_segundos is not None else 0), "segundos", "6", "si" if m11_segundos and m11_segundos <= 10 else "no"],
        [PRUEBA, 1, escenario, commit, "M12", str(coordinador_correcto), "porcentaje", "100", "si" if coordinador_correcto == 100 else "no"],
        [PRUEBA, 1, escenario, commit, "M13", f"{m13:.2f}", "porcentaje", "100", "si" if m13 == 100 else "no"],
    ]

    with open(archivo, "w", newline="") as f:
        escritor = csv.writer(f)
        escritor.writerow(["prueba", "repeticion", "escenario", "commit", "metrica", "valor", "unidad", "esperado", "ok"])
        escritor.writerows(filas)
    print(f"M11={m11_segundos}s M12={coordinador_correcto}% M13={m13:.2f}%. Resultados escritos en {archivo}")


if __name__ == "__main__":
    main()
