"""P5: pedidos-4 vuelve y recupera la coordinacion."""
from comun import Falla, ejecutar


def una_vez(tienda):
    if tienda.nodos()["pedidos-4"]["estado"] == "vivo":
        tienda.apagar("pedidos-4")
    try:
        tienda.esperar_coordinador(3)
    finally:
        tienda.encender("pedidos-4")
    try:
        tienda.esperar_coordinador(4)
    except Falla:
        tienda.medir("M12", 0, "%", 100, False)
        raise
    tienda.medir("M12", 100, "%", 100)
    return "los cuatro nodos reconocen otra vez a pedidos-4"


if __name__ == "__main__":
    ejecutar("P5", "pedidos-4 vuelve y coordina", una_vez)
