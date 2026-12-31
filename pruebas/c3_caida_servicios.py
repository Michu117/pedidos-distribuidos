"""C3: se apaga cada parte del sistema, una a una, y se comprueba que el resto sigue funcionando.

Solo en una PC. Hay tres clases de caida:
  sigue    la compra se confirma aunque esa parte no este
  espera   la compra se acepta y termina cuando la parte vuelve; lo que no depende de ella responde
  entrada  no se puede comprar mientras falta, pero lo que estaba en curso termina
"""
import time

from comun import FINALES, Falla, NoDisponible, correr, ejecutar, exigir

CASOS = {
    "pedidos-1": "sigue", "pedidos-2": "sigue", "pedidos-3": "sigue", "pedidos-4": "sigue",
    "validacion-1": "sigue", "validacion-2": "sigue", "validacion-3": "sigue", "validacion-4": "sigue",
    "monitor": "sigue", "redis": "sigue", "usuarios": "sigue", "usuarios-db": "sigue",
    "inventario": "espera", "pagos": "espera", "rabbitmq": "espera",
    "gateway": "entrada", "pedidos-db": "entrada", "inventario-db": "espera", "pagos-db": "espera",
}
SIN_CATALOGO = {"inventario", "inventario-db", "gateway"}
SIN_PEDIDOS = {"gateway", "pedidos-db"}
CORTE_S = 6


def insistir(accion, limite=60):
    """Repite mientras el sistema se recupera."""
    fin = time.monotonic() + limite
    while True:
        try:
            return accion()
        except NoDisponible as e:
            exigir(time.monotonic() < fin, f"despues de {limite} s sigue sin responder: {e}")
            time.sleep(1)


def terminar(tienda, pedidos, limite=120):
    fin, estados = time.monotonic() + limite, {}
    while len(estados) < len(pedidos):
        for p in pedidos:
            if p not in estados:
                estado = insistir(lambda p=p: tienda.pedir("GET", f"/pedidos/{p}"))["estado"]
                if estado in FINALES:
                    estados[p] = estado
        exigir(time.monotonic() < fin, f"{len(pedidos) - len(estados)} pedidos sin terminar en {limite} s")
        time.sleep(0.3)
    return list(estados.values())


def probar(tienda, producto, servicio, clase):
    insistir(lambda: tienda.reiniciar(producto, 100))
    pedidos = tienda.comprar_a_la_vez(8, producto)  # en curso al caer
    correr("docker", "compose", "kill", servicio)
    try:
        if servicio not in SIN_CATALOGO:
            exigir(tienda.pedir("GET", "/productos"), "el catalogo no responde")
        if servicio not in SIN_PEDIDOS:
            tienda.pedir("GET", "/pedidos")
            durante = tienda.comprar_a_la_vez(4, producto)
            pedidos += durante
        if clase == "sigue":
            estados = terminar(tienda, durante, 60)
            exigir(set(estados) == {"CONFIRMADO"}, f"compras durante la caida: {estados}")
        else:
            time.sleep(CORTE_S)
    except NoDisponible as e:
        raise Falla(f"algo que no depende de {servicio} dejo de responder: {e}") from e
    finally:
        correr("docker", "compose", "up", "-d", "--no-deps", "--no-recreate", "--wait", servicio)
    estados = terminar(tienda, pedidos)
    confirmados = estados.count("CONFIRMADO")
    if clase == "sigue":
        exigir(confirmados == len(pedidos), f"se confirmaron {confirmados} de {len(pedidos)}")
    quedan = insistir(lambda: tienda.disponible(producto))
    exigir(quedan == 100 - confirmados, f"{confirmados} confirmados y quedan {quedan} de 100")
    # Al volver, el sistema entero tiene que vender otra vez
    insistir(lambda: tienda.esperar_coordinador(4, 60))
    nuevo = terminar(tienda, [insistir(lambda: tienda.comprar(producto))])
    exigir(nuevo == ["CONFIRMADO"], f"despues de volver, una compra nueva quedo en {nuevo}")
    return f"{confirmados} confirmados y {len(pedidos) - confirmados} rechazados con devolucion"


def una_vez(tienda):
    if tienda.escenario != "una-pc":
        raise NoDisponible("esta prueba es solo para una PC")
    producto, malos = tienda.producto(), []
    for servicio, clase in CASOS.items():
        try:
            texto, bien = probar(tienda, producto, servicio, clase), True
        except Falla as e:
            texto, bien = str(e), False
            malos.append(servicio)
        print(f"    {servicio:14} {clase:8} {'bien' if bien else 'MAL '} {texto}", flush=True)
        tienda.medir("Resistencia", int(bien), "paso", 1, bien, caso=f"C3-{servicio}")
    exigir(not malos, f"fallan: {', '.join(malos)}")
    return f"{len(CASOS)} caidas superadas"


if __name__ == "__main__":
    ejecutar("C3", "caida de cada servicio", una_vez)
