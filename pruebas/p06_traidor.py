"""P6: con cada validador como traidor, los tres leales deciden igual y el pedido correcto se confirma."""
from analisis import consenso
from comun import VALIDADORES, NoDisponible, ejecutar, exigir


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    for traidor in VALIDADORES:
        try:
            tienda.traidor(traidor, True)
            pedido = tienda.comprar(producto)
            final = tienda.esperar_final([pedido])[pedido]
            c = consenso(tienda.exportar(correlacion=pedido), pedido, traidor)
        finally:
            tienda.traidor(traidor, False)
        if traidor not in c["traidores"]:
            raise NoDisponible(f"{traidor} no actuo como traidor")
        exigir(c["acuerdo"], f"con {traidor} traidor los leales no acordaron: {c['decisiones']}")
        exigir(c["decision"] == "APROBAR", f"con {traidor} traidor los leales rechazaron un pedido correcto")
        exigir(final["estado"] == "CONFIRMADO", f"con {traidor} traidor el pedido termino {final['estado']}")
    return "los cuatro casos se confirmaron con acuerdo entre los leales"


if __name__ == "__main__":
    ejecutar("P6", "un validador traidor", una_vez)
