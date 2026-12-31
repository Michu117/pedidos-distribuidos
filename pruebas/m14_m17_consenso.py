"""M14 a M17: acuerdo, decision correcta, mensajes y tiempo de OM(1).

40 casos: cada validador como traidor, con un pedido correcto y otro incorrecto, 5 veces cada uno.
Ademas, 10 pedidos correctos sin traidor. El tiempo de un caso es el del leal que mas tardo.
"""
import sys

from analisis import consenso
from comun import VALIDADORES, Falla, NoDisponible, Tienda, argumentos, direccion, guardar


def medir(tienda, producto, traidor, correcto):
    pedido = tienda.comprar(producto, 1, "tarjeta-ok" if correcto else "tarjeta-descuadre")
    tienda.esperar_final([pedido])
    c = consenso(tienda.exportar(correlacion=pedido), pedido, traidor)
    if c["duracion_ms"] is None:
        raise NoDisponible("ningun validador publico su DECISION: sigue activa ValidacionSimulada?")
    if traidor and traidor not in c["traidores"]:
        raise NoDisponible(f"{traidor} no actuo como traidor")
    return c


def filas_de(caso, repeticion, c, correcto):
    acierta = c["acuerdo"] and c["decision"] == ("APROBAR" if correcto else "RECHAZAR")
    base = {"prueba": caso, "repeticion": repeticion}
    return [
        {**base, "metrica": "M14", "valor": 100 * c["acuerdo"], "unidad": "%", "esperado": 100, "ok": c["acuerdo"]},
        {**base, "metrica": "M15", "valor": 100 * acierta, "unidad": "%", "esperado": 100, "ok": acierta},
        {**base, "metrica": "M16", "valor": c["mensajes"], "unidad": "mensajes", "esperado": 36, "ok": c["mensajes"] == 36},
        {**base, "metrica": "M17", "valor": c["duracion_ms"], "unidad": "ms", "esperado": "", "ok": True},
    ]


if __name__ == "__main__":
    a = argumentos(__doc__, repeticiones=5).parse_args()
    filas = []
    try:
        tienda = Tienda(a.url or direccion(a.escenario), a.escenario).entrar()
        producto = tienda.producto()
        tienda.reiniciar(producto, 1000)
        for v in VALIDADORES:
            tienda.traidor(v, False)
        for i in range(1, 2 * a.repeticiones + 1):
            filas += filas_de("sin-traidor-correcto", i, medir(tienda, producto, None, True), True)
        for correcto in (True, False):
            caso, n = "traidor-correcto" if correcto else "traidor-incorrecto", 0
            for traidor in VALIDADORES:
                try:
                    tienda.traidor(traidor, True)
                    for _ in range(a.repeticiones):
                        n += 1
                        c = medir(tienda, producto, traidor, correcto)
                        filas += filas_de(caso, n, c, correcto)
                        print(f"  {caso} {n}, {traidor}: {c['decisiones']}, {c['mensajes']} mensajes, {c['duracion_ms']} ms")
                finally:
                    tienda.traidor(traidor, False)
    except (NoDisponible, Falla) as e:
        sys.exit(f"NO SE PUDO MEDIR: {e}")
    if not a.sin_guardar:
        guardar("m14-m17", a.escenario, filas)
    malas = [f for f in filas if not f["ok"]]
    for f in malas:
        print(f"  mal: {f['prueba']} {f['repeticion']}, {f['metrica']} = {f['valor']}")
    print("OK" if not malas else f"FALLA: {len(malas)} de {len(filas)} mediciones")
    sys.exit(1 if malas else 0)
