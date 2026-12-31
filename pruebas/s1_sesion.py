"""S1: cada quien ve lo suyo, el panel es solo para administradores y se compra sin el servicio usuarios."""
import uuid

from comun import RespuestaHttp, Tienda, docker, ejecutar, esperar_sanos, exigir


def codigo(tienda, metodo, ruta, cuerpo=None, **encabezados):
    try:
        with tienda.enviar(metodo, ruta, cuerpo, encabezados) as r:
            return r.status
    except RespuestaHttp as e:
        return e.codigo


def rechaza(tienda, quien, esperado, peticiones):
    for metodo, ruta, cuerpo in peticiones:
        c = codigo(tienda, metodo, ruta, cuerpo, **{"Idempotency-Key": uuid.uuid4().hex})
        exigir(c == esperado, f"{quien}: {metodo} {ruta} respondio {c} y debia responder {esperado}")


def una_vez(admin):
    producto = admin.producto()
    admin.reiniciar(producto, 100)
    compra = ("POST", "/pedidos", {"items": [{"productoId": producto, "cantidad": 1}], "metodo": "tarjeta-ok"})
    ver_pedidos = ("GET", "/pedidos", None)
    de_admin = [("GET", "/monitor/nodos", None), ("GET", "/monitor/exportar", None),
                ("POST", "/monitor/fallas", {"proceso": "validacion-1", "tipo": "CTRL_TRAIDOR", "activo": False}),
                ("POST", f"/productos/{producto}/reiniciar", {"stock": 100})]

    anonimo = Tienda(admin.url, admin.escenario)
    exigir(anonimo.producto() == producto, "el catalogo debe verse sin sesion")
    rechaza(anonimo, "sin sesion", 401, [compra, ver_pedidos, *de_admin])

    ana, luis = (Tienda(admin.url, admin.escenario).registrar(f"{n}-{uuid.uuid4().hex[:8]}", uuid.uuid4().hex)
                 for n in ("ana", "luis"))
    rechaza(ana, "un cliente", 403, de_admin)
    pedido = ana.comprar(producto)
    ana.esperar_final([pedido])
    exigir(pedido in [p["id"] for p in ana.pedir("GET", "/pedidos")], "un cliente no ve su propio pedido")
    exigir(pedido not in [p["id"] for p in luis.pedir("GET", "/pedidos")], "un cliente ve la lista de otro")
    rechaza(luis, "otro cliente", 404, [("GET", f"/pedidos/{pedido}", None)])
    exigir(admin.pedir("GET", f"/pedidos/{pedido}")["id"] == pedido, "el administrador no ve el pedido")

    falsa = Tienda(admin.url, admin.escenario)
    falsa.cookie = ana.cookie + ".cambiada"
    rechaza(falsa, "una sesion cambiada", 401, [ver_pedidos])

    if admin.escenario != "una-pc":
        return "permisos correctos"
    docker("kill", "usuarios")
    try:
        final = ana.esperar_final([ana.comprar(producto)])
    finally:
        docker("start", "usuarios")
        esperar_sanos("usuarios")
    exigir([p["estado"] for p in final.values()] == ["CONFIRMADO"], "sin usuarios no se confirmo la compra")
    return "permisos correctos, y se compra sin el servicio usuarios"


if __name__ == "__main__":
    ejecutar("S1", "sesiones y permisos", una_vez)
