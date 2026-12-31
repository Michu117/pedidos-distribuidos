"""C1: 100 pedidos con 1, 5 y 20 clientes a la vez. Da M2 (finalizados) y M3 (tiempo por pedido).

Cada cliente compra, espera el resultado y vuelve a comprar.
"""
import statistics
from concurrent.futures import ThreadPoolExecutor

from comun import Falla, NoDisponible, ahora, ejecutar, exigir, trazas

PEDIDOS_POR_CASO = 100


def una_vez(tienda):
    productos = [p["id"] for p in tienda.pedir("GET", "/productos")]
    textos = []
    for clientes in (1, 5, 20):
        caso = f"C1-{clientes:02}-clientes"
        for p in productos:
            tienda.reiniciar(p, 1000)

        def comprar(i):
            pedido = tienda.comprar(productos[i % len(productos)])
            try:
                return pedido, tienda.esperar_final([pedido], 90)[pedido]["estado"]
            except Falla:
                return pedido, None

        desde = ahora()
        with ThreadPoolExecutor(clientes) as hilos:
            estados = dict(hilos.map(comprar, range(PEDIDOS_POR_CASO)))
        terminados = sum(e is not None for e in estados.values())
        tienda.medir("M2", 100 * terminados / PEDIDOS_POR_CASO, "%", 100, terminados == PEDIDOS_POR_CASO, caso)
        tiempos = [t["detalle"]["totalMs"] for t in trazas(tienda.exportar(desde=desde), "ESTADO_PEDIDO")
                   if t["detalle"]["estado"] == "CONFIRMADO" and t["correlacion"] in estados]
        if len(tiempos) < 2:
            raise NoDisponible("no hay trazas CONFIRMADO para medir el tiempo")
        p95 = statistics.quantiles(tiempos, n=100, method="inclusive")[94]
        for t in tiempos:
            tienda.medir("M3", t, "ms", caso=caso)
        tienda.medir("M3 percentil 95", round(p95, 1), "ms", caso=caso)
        exigir(terminados == PEDIDOS_POR_CASO, f"con {clientes} clientes terminaron {terminados} de {PEDIDOS_POR_CASO}")
        confirmados = sum(e == "CONFIRMADO" for e in estados.values())
        exigir(confirmados == PEDIDOS_POR_CASO, f"con {clientes} clientes se confirmaron {confirmados} de {PEDIDOS_POR_CASO}")
        textos.append(f"{clientes} clientes: {statistics.median(tiempos):.0f} ms, p95 {p95:.0f} ms")
    return "; ".join(textos)


if __name__ == "__main__":
    ejecutar("C1", "carga de 100 pedidos", una_vez)
