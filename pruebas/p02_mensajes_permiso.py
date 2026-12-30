"""P2: cada permiso de Ricart-Agrawala cuesta 2(N-1) = 6 mensajes. Necesita MUTEX_MODE=ricart."""
from analisis import mensajes_por_permiso
from comun import NoDisponible, ahora, ejecutar, exigir


def una_vez(tienda):
    producto = tienda.producto()
    tienda.reiniciar(producto, 100)
    desde = ahora()
    tienda.esperar_final(tienda.comprar_a_la_vez(4, producto))
    permisos = mensajes_por_permiso(tienda.exportar(desde=desde))
    if not permisos:
        raise NoDisponible("no hubo mensajes RA_*: levanta Pedidos con MUTEX_MODE=ricart")
    malos = {p: n for p, (n, _) in permisos.items() if n != 6}
    exigir(not malos, f"{len(malos)} de {len(permisos)} permisos no costaron 6 mensajes: {malos}")
    return f"{len(permisos)} permisos de 6 mensajes, {sum(r for _, r in permisos.values())} reenvios"


if __name__ == "__main__":
    ejecutar("P2", "6 mensajes por permiso con 4 nodos", una_vez)
