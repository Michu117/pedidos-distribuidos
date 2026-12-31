"""P8: 20 compras, cada una enviada dos veces a la vez con la misma Idempotency-Key. Da M4 (duplicados)."""
import uuid

from comun import ejecutar, exigir

COMPRAS = 20


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    antes = {p["id"] for p in tienda.pedir("GET", "/pedidos")}
    distintos, repetidas = set(), 0
    for _ in range(COMPRAS):
        ids = tienda.comprar_a_la_vez(2, producto, clave=uuid.uuid4().hex)
        repetidas += ids[0] != ids[1]
        distintos.update(ids)
    tienda.esperar_final(distintos)
    # Ademas de lo que respondio la API, lo que de verdad quedo guardado
    creados = {p["id"] for p in tienda.pedir("GET", "/pedidos")} - antes | distintos
    duplicados = len(creados) - COMPRAS
    tienda.medir("M4", duplicados, "pedidos", 0, duplicados == 0)
    exigir(duplicados == 0, f"{duplicados} pedidos de mas; {repetidas} compras devolvieron dos ids")
    quedan = tienda.disponible(producto)
    exigir(quedan == 100 - COMPRAS, f"quedan {quedan} unidades y debian ser {100 - COMPRAS}")
    return f"{COMPRAS} compras enviadas dos veces, {len(creados)} pedidos"


if __name__ == "__main__":
    ejecutar("P8", "compra repetida", una_vez)
