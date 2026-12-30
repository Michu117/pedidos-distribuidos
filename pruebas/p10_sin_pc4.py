"""P10: con la PC 4 desconectada, la tienda sigue vendiendo. En una PC se apagan sus dos procesos."""
from comun import ejecutar, exigir


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    try:
        tienda.apagar("pedidos-4", "validacion-4")
        finales = tienda.esperar_final(tienda.comprar_a_la_vez(10, producto), 120)
    finally:
        tienda.encender("pedidos-4", "validacion-4")
    confirmados = sum(p["estado"] == "CONFIRMADO" for p in finales.values())
    exigir(confirmados == 10, f"se confirmaron {confirmados} de 10 compras")
    return "10 de 10 compras confirmadas sin pc4"


if __name__ == "__main__":
    ejecutar("P10", "sin la PC 4", una_vez)
