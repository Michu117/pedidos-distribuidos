"""P9: se pierde el 20 % de los mensajes entre nodos de Pedidos. Todos los permisos se dan igual.

Necesita MUTEX_MODE=ricart.
"""
from analisis import dentro_a_la_vez, errores_de_marca, mensajes_por_permiso
from comun import PEDIDOS, NoDisponible, ahora, ejecutar, exigir, trazas


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    desde = ahora()
    try:
        tienda.red(PEDIDOS, perdida=0.2)
        finales = tienda.esperar_final(tienda.comprar_a_la_vez(10, producto), 120)
        mensajes = tienda.exportar(desde=desde)
    finally:
        tienda.red(PEDIDOS)
    perdidos = [t for t in trazas(mensajes, "MENSAJE_PERDIDO") if t["detalle"]["tipo"].startswith("RA_")]
    if not perdidos:
        raise NoDisponible("no se perdio ningun mensaje RA_*: usa MUTEX_MODE=ricart o repite la prueba")
    for t in trazas(mensajes, "ENTRA_SC"):
        tienda.medir("M10", t["detalle"]["esperaMs"], "ms")
    permisos = mensajes_por_permiso(mensajes)
    for distintos, repetidos in permisos.values():
        tienda.medir("M9", distintos + repetidos, "mensajes")  # con reenvios; los perdidos no llegan al Monitor
    _, errores = errores_de_marca(mensajes)
    tienda.medir("M6", len(errores), "errores", 0, not errores)
    confirmados = sum(p["estado"] == "CONFIRMADO" for p in finales.values())
    exigir(confirmados == 10, f"se confirmaron {confirmados} de 10 compras")
    exigir(dentro_a_la_vez(mensajes) == 1, "hubo mas de un nodo dentro de la seccion critica")
    reenvios = sum(r for _, r in permisos.values())
    return f"10 de 10 confirmadas con {len(perdidos)} mensajes perdidos y {reenvios} reenvios"


if __name__ == "__main__":
    ejecutar("P9", "20 % de perdida entre nodos de Pedidos", una_vez)
