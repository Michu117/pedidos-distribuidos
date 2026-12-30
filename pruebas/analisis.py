"""Cuentas sobre los mensajes exportados por el Monitor. No llaman a ningun servicio."""
from collections import defaultdict

from comun import VALIDADORES, trazas

# Respuesta -> comando que la provoca, dentro del mismo pedido
RESPUESTAS = {
    "INVENTARIO_STOCK": "INVENTARIO_CONSULTAR", "INVENTARIO_RESERVADO": "INVENTARIO_RESERVAR",
    "INVENTARIO_LIBERADO": "INVENTARIO_LIBERAR", "INVENTARIO_CONFIRMADO": "INVENTARIO_CONFIRMAR",
    "PAGO_AUTORIZADO": "PAGO_AUTORIZAR", "PAGO_RECHAZADO": "PAGO_AUTORIZAR", "PAGO_REEMBOLSADO": "PAGO_REEMBOLSAR",
    "VALIDACION_DECIDIDA": "VALIDACION_SOLICITAR",
}


def mensajes_por_permiso(mensajes):
    """{(recurso, solicitante, tsSolicitud): (mensajes distintos, reenvios)}"""
    distintos, total = defaultdict(set), defaultdict(int)
    for m in mensajes:
        if m["tipo"] in ("RA_REQUEST", "RA_REPLY"):
            solicitante = m["origen"] if m["tipo"] == "RA_REQUEST" else m["destino"]
            permiso = (m["datos"]["recurso"], solicitante, m["datos"]["tsSolicitud"])
            distintos[permiso].add((m["tipo"], m["origen"], m["destino"]))
            total[permiso] += 1
    return {p: (len(d), total[p] - len(d)) for p, d in distintos.items()}


def errores_de_marca(mensajes):
    """Compara cada respuesta con el mensaje que la provoco. Devuelve (pares revisados, errores).

    Quien responde ya recibio la solicitud, asi que su marca tiene que ser mayor.
    """
    primera = {}

    def anotar(clave, m):
        primera[clave] = min(m["lamport"], primera.get(clave, m["lamport"]))

    for m in mensajes:
        d = m["datos"]
        if m["tipo"] == "RA_REQUEST":
            anotar(("RA", d["recurso"], d["tsSolicitud"], m["origen"], m["destino"]), m)
        elif m["tipo"] == "OM_VALOR":
            anotar(("OM", m["correlacion"], d["general"], m["destino"]), m)
        elif m["tipo"] in RESPUESTAS.values():
            anotar((m["tipo"], m["correlacion"], d.get("productoId"), m["origen"], m["destino"]), m)
    pares, errores = 0, []
    for m in mensajes:
        d = m["datos"]
        if m["tipo"] == "RA_REPLY":
            clave = ("RA", d["recurso"], d["tsSolicitud"], m["destino"], m["origen"])
        elif m["tipo"] == "OM_REENVIO":
            clave = ("OM", m["correlacion"], d["general"], m["origen"])
        elif m["tipo"] in RESPUESTAS:
            clave = (RESPUESTAS[m["tipo"]], m["correlacion"], d.get("productoId"), m["destino"], m["origen"])
        else:
            continue
        if clave in primera:
            pares += 1
            if m["lamport"] <= primera[clave]:
                errores.append(f"{m['tipo']} de {m['origen']} con marca {m['lamport']}, "
                               f"pero la solicitud llevaba {primera[clave]}")
    return pares, errores


def dentro_a_la_vez(mensajes):
    """Maximo de nodos dentro de la seccion critica de un mismo producto, segun ENTRA_SC y SALE_SC."""
    dentro, maximo = defaultdict(set), 0
    for m in mensajes:
        if m["tipo"] == "TRAZA" and m["datos"]["evento"] in ("ENTRA_SC", "SALE_SC"):
            quienes = dentro[m["datos"]["detalle"]["recurso"]]
            if m["datos"]["evento"] == "ENTRA_SC":
                quienes.add(m["origen"])
                maximo = max(maximo, len(quienes))
            else:
                quienes.discard(m["origen"])
    return maximo


def consenso(mensajes, pedido, traidor=None):
    """Lo que paso en la validacion de un pedido. traidor es el nombre del validador, o None.

    Solo cuentan los validadores: PedidosSimulado tambien publica trazas DECISION de ejemplo.
    """
    propios = [m for m in mensajes if m["correlacion"] == pedido]
    decisiones = {m["origen"]: m["detalle"] for m in trazas(propios, "DECISION") if m["origen"] in VALIDADORES}
    leales = [v for v in VALIDADORES if v != traidor]
    de_leales = [decisiones[v]["decision"] for v in leales if v in decisiones]
    mintieron = {m["origen"] for m in trazas(propios, "VOTO") if m["origen"] in VALIDADORES and m["detalle"]["traidor"]}
    return {
        "decisiones": {v: d["decision"] for v, d in decisiones.items()},
        "acuerdo": len(de_leales) == len(leales) and len(set(de_leales)) == 1,
        "decision": de_leales[0] if de_leales else None,
        "mensajes": sum(m["tipo"] in ("OM_VALOR", "OM_REENVIO") for m in propios),
        "duracion_ms": max((decisiones[v]["duracionMs"] for v in leales if v in decisiones), default=None),
        "traidores": mintieron,
    }
