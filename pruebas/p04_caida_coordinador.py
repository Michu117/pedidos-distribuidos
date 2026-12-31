"""P4: se apaga pedidos-4, que coordina, con pedidos a medias. Coordina pedidos-3 y los termina.

Da M11 (segundos sin coordinador), M12 (coordinador correcto) y M13 (pedidos recuperados).
"""
import time

from comun import FINALES, NoDisponible, ahora, ejecutar, exigir, segundos, trazas

CAIDO, VIVOS = "pedidos-4", {"pedidos-1", "pedidos-2", "pedidos-3"}


def sin_coordinador(mensajes):
    """(segundos, elegidos): del ultimo latido del caido al ultimo nodo vivo que anuncia al nuevo."""
    ultimo = max((i for i, m in enumerate(mensajes) if m["tipo"] == "LATIDO" and m["origen"] == CAIDO), default=None)
    if ultimo is None:
        raise NoDisponible(f"el Monitor no recibio latidos de {CAIDO}")
    anuncios = [t for t in trazas(mensajes[ultimo:], "COORDINADOR") if t["origen"] in VIVOS]
    if {t["origen"] for t in anuncios} != VIVOS:
        raise NoDisponible("no todos los nodos vivos publicaron su traza COORDINADOR")
    return (segundos(anuncios[-1]["recibidoEn"]) - segundos(mensajes[ultimo]["recibidoEn"]),
            {t["detalle"]["coordinador"] for t in anuncios})


def una_vez(tienda):
    producto = tienda.producto()
    tienda.esperar_coordinador(4)
    tienda.reiniciar(producto, 100)
    desde = ahora()
    try:
        # Con ricart, sus mensajes lentos dejan los pedidos de pedidos-4 esperando el permiso
        tienda.red([CAIDO], retraso_ms=2000)
        time.sleep(1)  # que haya al menos un latido suyo desde el principio de la medicion
        pedidos = tienda.comprar_a_la_vez(20, producto)
        tienda.apagar(CAIDO)
        tienda.esperar_coordinador(3)
        finales = tienda.esperar_final(pedidos, 90)
        mensajes = tienda.exportar(desde=desde)
    finally:
        tienda.encender(CAIDO)
        tienda.red([CAIDO])  # si solo se corto la red, el proceso conserva el retraso
    tiempo, elegidos = sin_coordinador(mensajes)
    tienda.medir("M11", round(tiempo, 2), "s")
    tienda.medir("M12", 100 * (elegidos == {3}), "%", 100, elegidos == {3})

    suyos = [t for t in trazas(mensajes, "ESTADO_PEDIDO") if t["origen"] == CAIDO and t["correlacion"] in finales]
    a_medias = {t["correlacion"] for t in suyos} - {t["correlacion"] for t in suyos if t["detalle"]["estado"] in FINALES}
    if not a_medias:
        raise NoDisponible(f"ningun pedido quedo a medias en {CAIDO}: repite la prueba")
    bien = sum(finales[p]["estado"] == "CONFIRMADO" for p in a_medias)
    tienda.medir("M13", round(100 * bien / len(a_medias), 1), "%", 100, bien == len(a_medias))
    exigir(elegidos == {3}, f"se eligio a {sorted(elegidos)}")
    exigir(bien == len(a_medias), f"se confirmaron {bien} de {len(a_medias)} pedidos a medias")
    confirmados = sum(p["estado"] == "CONFIRMADO" for p in finales.values())
    exigir(tienda.disponible(producto) == 100 - confirmados,
           f"hay {confirmados} confirmados y quedan {tienda.disponible(producto)} de 100 unidades")
    return f"coordina pedidos-3 a los {tiempo:.1f} s y termino {bien} pedidos a medias"


if __name__ == "__main__":
    ejecutar("P4", "caida del coordinador con pedidos a medias", una_vez)
