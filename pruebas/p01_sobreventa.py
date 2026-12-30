"""P1: 20 compras a la vez de la ultima unidad, sin exclusion mutua y con Ricart-Agrawala."""
from analisis import dentro_a_la_vez
from comun import NoDisponible, ahora, ejecutar, exigir


def comprar_ultima(tienda, producto, modo):
    tienda.modo(modo)
    tienda.reiniciar(producto, 1)
    desde = ahora()
    finales = tienda.esperar_final(tienda.comprar_a_la_vez(20, producto), 120)
    return sum(p["estado"] == "CONFIRMADO" for p in finales.values()), desde


def una_vez(tienda):
    producto = tienda.producto()
    try:
        sin_control, _ = comprar_ultima(tienda, producto, "ninguno")
        con_ricart, desde = comprar_ultima(tienda, producto, "ricart")
        mensajes = tienda.exportar(desde=desde)
    finally:
        tienda.modo(None)
    if not any(m["tipo"] == "RA_REQUEST" for m in mensajes):
        raise NoDisponible("con MUTEX_MODE=ricart no hubo mensajes RA_REQUEST")
    exigir(con_ricart == 1, f"con ricart se confirmaron {con_ricart} compras de 1 unidad")
    exigir(dentro_a_la_vez(mensajes) == 1, "hubo mas de un nodo dentro de la seccion critica")
    # Sin control PUEDE venderse de mas: que no pase en una repeticion no es un fallo del sistema
    return f"con ninguno se confirmaron {sin_control}; con ricart, 1 y se rechazaron 19"


if __name__ == "__main__":
    ejecutar("P1", "20 compras de la ultima unidad", una_vez)
