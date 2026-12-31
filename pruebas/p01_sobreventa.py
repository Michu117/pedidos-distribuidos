"""P1: 20 compras a la vez de la ultima unidad, sin exclusion mutua y con Ricart-Agrawala.

Da M7 (unidades vendidas de mas) y M8 (nodos dentro a la vez).
"""
from analisis import dentro_a_la_vez
from comun import NoDisponible, ahora, ejecutar, exigir


def comprar_ultima(tienda, producto):
    tienda.reiniciar(producto, 1)
    desde = ahora()
    finales = tienda.esperar_final(tienda.comprar_a_la_vez(20, producto), 120)
    return sum(p["estado"] == "CONFIRMADO" for p in finales.values()), desde


def una_vez(tienda, repeticiones=1):
    producto = tienda.producto()
    sin_control, con_ricart, juntos = [], [], []
    try:
        # Cambiar de modo reinicia los nodos: se hacen todas las repeticiones de uno y luego las del otro
        tienda.modo("ninguno")
        for i in range(1, repeticiones + 1):
            vendidas, _ = comprar_ultima(tienda, producto)
            sin_control.append(vendidas)
            tienda.medir("M7", vendidas - 1, "unidades", caso="P1-ninguno", repeticion=i)
        tienda.modo("ricart")
        for i in range(1, repeticiones + 1):
            vendidas, desde = comprar_ultima(tienda, producto)
            mensajes = tienda.exportar(desde=desde)
            if not any(m["tipo"] == "RA_REQUEST" for m in mensajes):
                raise NoDisponible("con MUTEX_MODE=ricart no hubo mensajes RA_REQUEST")
            con_ricart.append(vendidas)
            juntos.append(dentro_a_la_vez(mensajes))
            tienda.medir("M7", vendidas - 1, "unidades", 0, vendidas == 1, "P1-ricart", i)
            tienda.medir("M8", juntos[-1], "nodos", 1, juntos[-1] == 1, "P1-ricart", i)
    finally:
        tienda.modo(None)
    exigir(set(con_ricart) == {1}, f"con ricart se confirmaron {con_ricart} compras de 1 unidad")
    exigir(set(juntos) == {1}, "hubo mas de un nodo dentro de la seccion critica")
    # Sin control PUEDE venderse de mas: que no pase en una repeticion no es un fallo del sistema
    return f"confirmadas de 1 unidad: con ninguno {sin_control}, con ricart {con_ricart}"


if __name__ == "__main__":
    ejecutar("P1", "20 compras de la ultima unidad", una_vez, juntas=True)
