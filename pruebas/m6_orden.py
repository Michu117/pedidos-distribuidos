#!/usr/bin/env python3
"""M6: verificacion del orden causal mediante marcas Lamport."""

import argparse
import csv
import json
import sys
from collections import defaultdict
from pathlib import Path

RESPUESTAS = {
    "RA_REPLY": "RA_REQUEST",
    "VALIDACION_DECIDIDA": "VALIDACION_SOLICITAR",
    "INVENTARIO_STOCK": "INVENTARIO_CONSULTAR",
    "INVENTARIO_RESERVADO": "INVENTARIO_RESERVAR",
    "INVENTARIO_LIBERADO": "INVENTARIO_LIBERAR",
    "INVENTARIO_CONFIRMADO": "INVENTARIO_CONFIRMAR",
    "PAGO_AUTORIZADO": "PAGO_AUTORIZAR",
    "PAGO_RECHAZADO": "PAGO_AUTORIZAR",
    "PAGO_REEMBOLSADO": "PAGO_REEMBOLSAR",
}

COLUMNAS = {
    "recibidoEn", "id", "tipo", "origen", "destino",
    "lamport", "fechaHora", "correlacion", "datos",
}


def cargar_csv(ruta):
    mensajes = []
    vistos = {}

    with open(ruta, encoding="utf-8-sig", newline="") as archivo:
        lector = csv.DictReader(archivo)

        faltantes = COLUMNAS - set(lector.fieldnames or [])

        if faltantes:
            raise ValueError(
                f"Columnas faltantes: {sorted(faltantes)}"
            )

        for fila in lector:
            try:
                fila["lamport"] = int(fila["lamport"])
                fila["datos"] = json.loads(fila["datos"] or "{}")

                if fila["lamport"] < 0:
                    raise ValueError("Lamport negativo")

                if not isinstance(fila["datos"], dict):
                    raise ValueError("datos debe ser un objeto JSON")

                if not fila["id"]:
                    raise ValueError("Identificador vacio")

            except (ValueError, TypeError) as error:
                raise ValueError(
                    f"Linea {lector.line_num}: {error}"
                ) from error

            identificador = fila["id"]

            if identificador in vistos:
                anterior = vistos[identificador]

                campos = COLUMNAS - {"recibidoEn"}

                if any(anterior[c] != fila[c] for c in campos):
                    raise ValueError(
                        f"ID duplicado inconsistente: {identificador}"
                    )

                continue

            vistos[identificador] = fila
            mensajes.append(fila)

    return mensajes


def clave(mensaje, respuesta=False):
    tipo = mensaje["tipo"]

    if respuesta:
        tipo = RESPUESTAS[tipo]
        origen = mensaje["destino"]
        destino = mensaje["origen"]
    else:
        origen = mensaje["origen"]
        destino = mensaje["destino"]

    if tipo == "RA_REQUEST":
        datos = mensaje["datos"]

        recurso = datos.get("recurso")
        ts = datos.get("tsSolicitud")

        if not recurso or ts is None:
            return None

        return tipo, origen, destino, recurso, ts

    correlacion = mensaje["correlacion"]

    if not correlacion:
        return None

    return tipo, origen, destino, correlacion


def analizar(mensajes):
    solicitudes = defaultdict(list)

    for mensaje in mensajes:
        if mensaje["tipo"] in RESPUESTAS.values():
            identificador = clave(mensaje)

            if identificador is not None:
                solicitudes[identificador].append(mensaje)

    resultados = {
        "correctos": [],
        "violaciones": [],
        "sin_solicitud": [],
        "ambiguos": [],
    }

    for respuesta in mensajes:
        if respuesta["tipo"] not in RESPUESTAS:
            continue

        identificador = clave(respuesta, respuesta=True)

        candidatos = solicitudes.get(identificador, [])

        if not candidatos:
            resultados["sin_solicitud"].append(respuesta)
            continue

        # Con reintentos pueden existir varias solicitudes
        # compatibles. No se escoge una arbitrariamente.
        marcas = [s["lamport"] for s in candidatos]
        marca_respuesta = respuesta["lamport"]

        if marca_respuesta > max(marcas):
            resultados["correctos"].append(
                (candidatos, respuesta)
            )

        elif marca_respuesta <= min(marcas):
            resultados["violaciones"].append(
                (candidatos, respuesta)
            )

        else:
            resultados["ambiguos"].append(
                (candidatos, respuesta)
            )

    return resultados


def mostrar(resultados):
    correctos = len(resultados["correctos"])
    errores = len(resultados["violaciones"])
    faltantes = len(resultados["sin_solicitud"])
    ambiguos = len(resultados["ambiguos"])

    verificadas = correctos + errores

    print("\n=== M6: ORDEN CAUSAL DE LAMPORT ===")
    print(f"Respuestas correctas:       {correctos}")
    print(f"Violaciones confirmadas:    {errores}")
    print(f"Respuestas sin solicitud:  {faltantes}")
    print(f"Respuestas ambiguas:        {ambiguos}")
    print(f"Respuestas verificadas:     {verificadas}")
    print(f"M6:                        {errores}")

    if verificadas:
        porcentaje = correctos / verificadas * 100
        print(f"Cumplimiento verificado:    {porcentaje:.2f}%")

    for candidatos, respuesta in resultados["violaciones"]:
        print(
            "VIOLACION:",
            respuesta["tipo"],
            respuesta["id"],
            "solicitudes=",
            [s["lamport"] for s in candidatos],
            "respuesta=",
            respuesta["lamport"],
        )

    for respuesta in resultados["sin_solicitud"]:
        print(
            "SIN SOLICITUD:",
            respuesta["tipo"],
            respuesta["id"],
        )

    for candidatos, respuesta in resultados["ambiguos"]:
        print(
            "AMBIGUO:",
            respuesta["tipo"],
            respuesta["id"],
            "solicitudes=",
            [s["lamport"] for s in candidatos],
            "respuesta=",
            respuesta["lamport"],
        )

    if errores:
        print("RESULTADO: FALLO")
        return 1

    if not verificadas or faltantes or ambiguos:
        print("RESULTADO: INCONCLUSO")
        return 2

    print("RESULTADO: OK")
    return 0


def guardar_resultado(args, resultados, codigo):
    ruta = Path(args.salida)
    ruta.parent.mkdir(parents=True, exist_ok=True)

    columnas = [
        "prueba", "repeticion", "escenario", "commit",
        "metrica", "valor", "unidad", "esperado", "ok",
    ]

    fila = {
        "prueba": "P3",
        "repeticion": args.repeticion,
        "escenario": args.escenario,
        "commit": args.commit,
        "metrica": "M6",
        "valor": (
            "" if codigo == 2
            else len(resultados["violaciones"])
        ),
        "unidad": "errores",
        "esperado": 0,
        "ok": "si" if codigo == 0 else "no",
    }

    existe = ruta.exists() and ruta.stat().st_size > 0

    with ruta.open("a", encoding="utf-8", newline="") as archivo:
        escritor = csv.DictWriter(archivo, fieldnames=columnas)

        if not existe:
            escritor.writeheader()

        escritor.writerow(fila)

    print(f"Resultado guardado en: {ruta}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)

    parser.add_argument("csv", type=Path)

    parser.add_argument(
        "--escenario",
        choices=["una-pc", "tailscale", "router"],
    )

    parser.add_argument("--repeticion", type=int)
    parser.add_argument("--commit")
    parser.add_argument("--salida", type=Path)

    args = parser.parse_args()

    if args.salida:
        if (
            not args.escenario
            or not args.commit
            or args.repeticion is None
            or args.repeticion < 1
        ):
            parser.error(
                "--salida requiere escenario, commit "
                "y repeticion positiva"
            )

        if args.csv.name == "ejemplo.csv":
            parser.error(
                "No guardar datos de ejemplo como mediciones reales"
            )

    try:
        mensajes = cargar_csv(args.csv)

        print(f"Archivo: {args.csv}")
        print(f"Mensajes unicos: {len(mensajes)}")

        resultados = analizar(mensajes)
        codigo = mostrar(resultados)

        if args.salida:
            guardar_resultado(args, resultados, codigo)

        return codigo

    except (OSError, ValueError, TypeError) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
