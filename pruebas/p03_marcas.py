"""P3: toda respuesta lleva una marca de Lamport mayor que la del mensaje que la provoco."""
from analisis import errores_de_marca
from comun import NoDisponible, ahora, ejecutar, exigir


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    desde = ahora()
    tienda.esperar_final(tienda.comprar_a_la_vez(8, producto))
    pares, errores = errores_de_marca(tienda.exportar(desde=desde))
    if not pares:
        raise NoDisponible("no hay respuestas para comparar")
    tienda.medir("M6", len(errores), "errores", 0, not errores)
    exigir(not errores, f"{len(errores)} de {pares} marcas mal. La primera: {errores[:1]}")
    return f"{pares} respuestas revisadas, 0 errores de orden"


if __name__ == "__main__":
    ejecutar("P3", "marcas de Lamport", una_vez)
