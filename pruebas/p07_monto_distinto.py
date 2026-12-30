"""P7: se cobra un monto distinto al total. Los validadores rechazan y vuelven el stock y el dinero."""
from analisis import consenso
from comun import ejecutar, exigir


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    pedido = tienda.comprar(producto, 2, "tarjeta-descuadre")
    final = tienda.esperar_final([pedido])[pedido]
    mensajes = tienda.exportar(correlacion=pedido)
    c = consenso(mensajes, pedido)
    tipos = {m["tipo"] for m in mensajes}
    exigir(c["acuerdo"] and c["decision"] == "RECHAZAR", f"los validadores no rechazaron: {c['decisiones']}")
    exigir(final["estado"] == "RECHAZADO", f"el pedido termino {final['estado']}")
    exigir("PAGO_REEMBOLSADO" in tipos, "no se devolvio el dinero")
    exigir("INVENTARIO_LIBERADO" in tipos, "no se libero la reserva")
    exigir(tienda.disponible(producto) == 100, "el stock no volvio a su valor")
    return "rechazado, con el dinero y el stock devueltos"


if __name__ == "__main__":
    ejecutar("P7", "monto cobrado distinto al total", una_vez)
