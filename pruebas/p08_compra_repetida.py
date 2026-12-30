"""P8: la misma compra enviada dos veces a la vez, con la misma Idempotency-Key, crea un solo pedido."""
import uuid

from comun import ejecutar, exigir


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    antes = {p["id"] for p in tienda.pedir("GET", "/pedidos")}
    for _ in range(5):
        ids = tienda.comprar_a_la_vez(2, producto, clave=uuid.uuid4().hex)
        exigir(ids[0] == ids[1], f"la misma compra devolvio dos pedidos: {ids}")
        tienda.esperar_final(ids)
        antes.add(ids[0])
    sobran = {p["id"] for p in tienda.pedir("GET", "/pedidos")} - antes
    exigir(not sobran, f"aparecieron {len(sobran)} pedidos de mas")
    exigir(tienda.disponible(producto) == 95, f"quedan {tienda.disponible(producto)} unidades y debian ser 95")
    return "5 compras enviadas dos veces, 5 pedidos"


if __name__ == "__main__":
    ejecutar("P8", "compra repetida", una_vez)
