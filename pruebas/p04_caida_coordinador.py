"""P4: se apaga pedidos-4, que coordina, con pedidos a medias. Coordina pedidos-3 y los termina."""
from comun import NoDisponible, ahora, ejecutar, exigir, trazas


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    tienda.esperar_coordinador(4)
    desde = ahora()
    try:
        # Con ricart, sus mensajes lentos dejan los pedidos de pedidos-4 esperando el permiso
        tienda.red(["pedidos-4"], retraso_ms=2000)
        pedidos = tienda.comprar_a_la_vez(20, producto)
        tienda.apagar("pedidos-4")
        tienda.esperar_coordinador(3)
        finales = tienda.esperar_final(pedidos, 90)
        estados = trazas(tienda.exportar(desde=desde), "ESTADO_PEDIDO")
    finally:
        tienda.encender("pedidos-4")  # al arrancar de nuevo ya no tiene el retraso
    retomados = {t["correlacion"] for t in estados if t["detalle"]["retomado"]} & set(pedidos)
    if not retomados:
        raise NoDisponible("ningun pedido quedo a medias en pedidos-4: repite la prueba")
    malos = [p for p in retomados if finales[p]["estado"] != "CONFIRMADO"]
    exigir(not malos, f"{len(malos)} pedidos retomados terminaron rechazados")
    return f"coordina pedidos-3 y termino {len(retomados)} pedidos a medias"


if __name__ == "__main__":
    ejecutar("P4", "caida del coordinador con pedidos a medias", una_vez)
