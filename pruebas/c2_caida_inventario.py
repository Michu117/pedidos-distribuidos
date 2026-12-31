"""C2: Inventario se apaga 10 s con pedidos en curso y vuelve. Todos deben terminar. Da M5."""
import time

from comun import Falla, NoDisponible, docker, ejecutar, esperar_sanos, exigir

CORTE_S = 10


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    en_una_pc = tienda.escenario == "una-pc"
    if not en_una_pc:
        input("  >> Prepara pc2 y pulsa Enter: hay que apagar Inventario en cuanto salgan las compras")
    pedidos = tienda.comprar_a_la_vez(20, producto)
    if en_una_pc:
        docker("kill", "inventario")
    else:
        input("  >> Ya. En pc2: docker kill inventario   Despues pulsa Enter")
    try:
        en_curso = [p for p in pedidos
                    if tienda.pedir("GET", f"/pedidos/{p}")["estado"] not in ("CONFIRMADO", "RECHAZADO")]
        time.sleep(CORTE_S)
    finally:
        if en_una_pc:
            docker("start", "inventario")
            esperar_sanos("inventario")
        else:
            input("  >> En pc2: docker start inventario   Despues pulsa Enter")
    if not en_curso:
        raise NoDisponible("ningun pedido estaba en curso al apagar Inventario: repite la prueba")
    try:
        finales = tienda.esperar_final(en_curso, 120)
        terminados = len(finales)
    except Falla:
        terminados = sum(tienda.pedir("GET", f"/pedidos/{p}")["estado"] in ("CONFIRMADO", "RECHAZADO") for p in en_curso)
    tienda.medir("M5", round(100 * terminados / len(en_curso), 1), "%", 100, terminados == len(en_curso))
    exigir(terminados == len(en_curso), f"terminaron {terminados} de {len(en_curso)} pedidos en curso")
    todos = tienda.esperar_final(pedidos, 60)
    confirmados = sum(p["estado"] == "CONFIRMADO" for p in todos.values())
    for _ in range(20):  # el gateway tarda hasta 5 s en volver a encontrar a Inventario
        try:
            quedan = tienda.disponible(producto)
            break
        except NoDisponible:
            time.sleep(1)
    else:
        raise NoDisponible("Inventario volvio, pero el gateway no llega a el")
    exigir(quedan == 100 - confirmados, f"hay {confirmados} confirmados y quedan {quedan} de 100 unidades")
    return f"{terminados} de {len(en_curso)} en curso terminaron; {confirmados} de 20 confirmados y el stock cuadra"


if __name__ == "__main__":
    ejecutar("C2", "caida de Inventario", una_vez)
