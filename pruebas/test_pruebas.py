"""Pruebas de los scripts, sin Docker: con pruebas/ejemplo.csv y con un gateway falso.

    python3 -m unittest discover -s pruebas
"""
import contextlib
import csv
import http.server
import io
import json
import pathlib
import sys
import tempfile
import threading
import unittest
import uuid
from unittest import mock

import analisis
import comun
import p01_sobreventa, p02_mensajes_permiso, p03_marcas, p04_caida_coordinador, p05_vuelve_coordinador
import c1_carga, c2_caida_inventario
import p06_traidor, p07_monto_distinto, p08_compra_repetida, p09_perdida, p10_sin_pc4
import s1_sesion
import resumen

EJEMPLO = pathlib.Path(__file__).with_name("ejemplo.csv")


class ConElEjemplo(unittest.TestCase):
    def setUp(self):
        with EJEMPLO.open(encoding="utf-8", newline="") as f:
            self.mensajes = comun.leer_csv(f)
        pedidos = dict.fromkeys(m["correlacion"] for m in self.mensajes if m["tipo"] == "OM_VALOR")
        self.con_traidor, self.descuadre = pedidos

    def test_permisos(self):
        permisos = analisis.mensajes_por_permiso(self.mensajes)
        self.assertTrue(permisos)
        self.assertEqual({n for n, _ in permisos.values()}, {6})
        self.assertEqual(analisis.dentro_a_la_vez(self.mensajes), 1)

    def test_marcas(self):
        pares, errores = analisis.errores_de_marca(self.mensajes)
        self.assertGreater(pares, 20)
        self.assertEqual(errores, [])
        next(m for m in self.mensajes if m["tipo"] == "PAGO_AUTORIZADO")["lamport"] = 1
        self.assertEqual(len(analisis.errores_de_marca(self.mensajes)[1]), 1)

    def test_consenso(self):
        c = analisis.consenso(self.mensajes, self.con_traidor, "validacion-3")
        self.assertEqual((c["acuerdo"], c["decision"], c["mensajes"], c["traidores"]), (True, "APROBAR", 36, {"validacion-3"}))
        self.assertEqual(analisis.consenso(self.mensajes, self.descuadre)["decision"], "RECHAZAR")

    def test_un_leal_que_no_decide_rompe_el_acuerdo(self):
        faltando = [m for m in self.mensajes if not (m["origen"] == "validacion-1" and m["datos"].get("evento") == "DECISION")]
        self.assertFalse(analisis.consenso(faltando, self.con_traidor, "validacion-3")["acuerdo"])


class Falso(http.server.BaseHTTPRequestHandler):
    """Gateway minimo. `mal` activa un defecto que la prueba correspondiente debe detectar."""
    protocol_version = "HTTP/1.1"
    candado = threading.Lock()

    @classmethod
    def limpiar(cls, mal=None):
        cls.mal, cls.stock, cls.pedidos, cls.claves, cls.mensajes = mal, 100, {}, {}, []
        cls.traidores, cls.perdida, cls.caidos, cls.marca, cls.modo = set(), False, set(), 0, "ricart"

    def log_message(self, *_):
        pass

    def usuario(self):
        """La sesion falsa es el nombre del usuario, sin firma."""
        cookie = self.headers["Cookie"] or ""
        return cookie[len("sesion="):] if cookie.startswith("sesion=") and cookie.count(".") == 0 else None

    def negado(self, admin):
        """Responde 401 o 403 si a quien pide le falta sesion o permiso."""
        usuario = self.usuario()
        codigo = 401 if not usuario else 403 if admin and usuario != "admin" else None
        if codigo is None or self.mal == "sin-permisos":
            return False
        self.send_error(codigo)
        return True

    def abrir(self, usuario):
        self.send_response(200)
        self.send_header("Set-Cookie", f"sesion={usuario}; HttpOnly")
        self.send_header("Content-Length", "2")
        self.end_headers()
        self.wfile.write(b"{}")

    def responder(self, cuerpo, tipo="application/json"):
        datos = (cuerpo if isinstance(cuerpo, str) else json.dumps(cuerpo)).encode()
        self.send_response(200)
        self.send_header("Content-Type", tipo)
        self.send_header("Content-Length", str(len(datos)))
        self.end_headers()
        self.wfile.write(datos)

    @classmethod
    def poner(cls, tipo, origen, destino, pedido, datos, marca=None):
        cls.marca += 1
        cls.mensajes.append({"recibidoEn": comun.ahora(), "id": str(uuid.uuid4()), "tipo": tipo, "origen": origen,
                             "destino": destino, "lamport": marca or cls.marca, "fechaHora": comun.ahora(),
                             "correlacion": pedido, "datos": json.dumps(datos)})

    @classmethod
    def traza(cls, evento, origen, pedido, **detalle):
        cls.poner("TRAZA", origen, "monitor", pedido, {"evento": evento, "detalle": detalle})

    def do_GET(self):
        cls, ruta = Falso, self.path.split("?")[0]
        if ruta != "/api/productos" and self.negado(admin="/monitor" in ruta):
            return
        if ruta == "/api/productos":
            self.responder([{"id": 7, "disponible": cls.stock}])
        elif ruta == "/api/pedidos":
            self.responder([p for p in cls.pedidos.values() if self.suyo(p)])
        elif ruta.startswith("/api/pedidos/"):
            pedido = cls.pedidos[ruta.rsplit("/", 1)[1]]
            if not self.suyo(pedido):
                self.send_error(404)
                return
            self.responder({**pedido, "estado": "RECIBIDO"} if "inventario" in cls.caidos else pedido)
        elif ruta == "/api/monitor/nodos":
            coordina = 3 if "pedidos-4" in cls.caidos or cls.mal == "no-vuelve" else 4
            self.responder([{"proceso": p, "estado": "caido" if p in cls.caidos else "vivo", "coordinador": coordina}
                            for p in comun.PEDIDOS + comun.VALIDADORES])
        else:
            salida = io.StringIO()
            tabla = csv.DictWriter(salida, ["recibidoEn", "id", "tipo", "origen", "destino", "lamport", "fechaHora", "correlacion", "datos"])
            tabla.writeheader()
            tabla.writerows(cls.mensajes)
            self.responder(salida.getvalue(), "text/csv")

    def suyo(self, pedido):
        return self.mal == "ve-ajenos" or self.usuario() in ("admin", pedido["usuario"])

    def do_POST(self):
        cls = Falso
        d = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if self.path.startswith("/api/usuarios/"):
            self.abrir(d["usuario"])
            return
        if self.negado(admin=self.path != "/api/pedidos"):
            return
        with cls.candado:
            if self.path.endswith("/reiniciar"):
                cls.stock = d["stock"]
                self.responder({})
            elif self.path == "/api/monitor/fallas":
                if d["tipo"] == "CTRL_TRAIDOR":
                    (cls.traidores.add if d["activo"] else cls.traidores.discard)(d["proceso"])
                else:
                    cls.perdida = d["perdida"] > 0
                self.responder("")
            else:
                clave = self.headers["Idempotency-Key"]
                if clave not in cls.claves or cls.mal == "duplica":
                    cls.claves[clave] = self.procesar(d)
                self.responder({"pedidoId": cls.claves[clave], "estado": "RECIBIDO"})

    def procesar(self, d):
        cls, pedido, cantidad = Falso, uuid.uuid4().hex, d["items"][0]["cantidad"]
        permiso = {"recurso": "producto:7", "tsSolicitud": cls.marca + 1}
        if cls.modo == "ricart":
            for otro in ("pedidos-2", "pedidos-3", "pedidos-4"):
                cls.poner("RA_REQUEST", "pedidos-1", otro, None, permiso)
                if not (cls.mal == "falta-reply" and otro == "pedidos-3"):
                    cls.poner("RA_REPLY", otro, "pedidos-1", None, permiso, 1 if cls.mal == "marca" else None)
        if cls.perdida:
            cls.traza("MENSAJE_PERDIDO", "pedidos-1", None, tipo="RA_REQUEST", destino="pedidos-2")
        cls.traza("ENTRA_SC", "pedidos-1", None, **permiso, esperaMs=1)
        if cls.mal == "dos-dentro":
            cls.traza("ENTRA_SC", "pedidos-2", None, **permiso, esperaMs=1)
        cls.traza("SALE_SC", "pedidos-1", None, **permiso)
        hay = cls.stock >= cantidad or cls.modo == "ninguno" or cls.mal == "sobreventa"
        correcto = d["metodo"] == "tarjeta-ok"
        if hay:
            for v in comun.VALIDADORES:
                miente = v in cls.traidores
                decision = "APROBAR" if correcto else "RECHAZAR"
                if cls.mal == "desacuerdo" and v == "validacion-2":
                    decision = "RECHAZAR"
                cls.traza("VOTO", v, pedido, general=int(v[-1]), valor=decision, ronda=1, traidor=miente)
                cls.traza("DECISION", v, pedido, decision="RECHAZAR" if miente else decision, votos={}, duracionMs=5)
            for _ in range(36):
                cls.poner("OM_VALOR", "validacion-1", "validacion-2", pedido, {"general": 1, "valor": "APROBAR"})
            if correcto:
                cls.stock -= cantidad
            else:
                cls.poner("INVENTARIO_LIBERADO", "inventario", "pedidos-1", pedido, {"productoId": 7})
                if cls.mal != "sin-reembolso":
                    cls.poner("PAGO_REEMBOLSADO", "pagos", "pedidos-1", pedido, {"pagoId": "1"})
        estado = "CONFIRMADO" if hay and correcto and not (cls.mal == "pc4" and cls.caidos) else "RECHAZADO"
        cls.traza("ESTADO_PEDIDO", "pedidos-4", pedido, estado="RECIBIDO", nodo=4, totalMs=0, retomado=False)
        cls.traza("ESTADO_PEDIDO", "pedidos-3", pedido, estado=estado, nodo=3, totalMs=9, retomado=True)
        cls.pedidos[pedido] = {"id": pedido, "usuario": self.usuario(), "estado": estado}
        return pedido


class Servidor(http.server.ThreadingHTTPServer):
    daemon_threads = True
    request_queue_size = 64  # las compras llegan de 20 en 20


def docker_falso(*comando):
    if comando[:2] == ("docker", "kill"):
        Falso.caidos.update(comando[2:])
        if "pedidos-4" in comando:
            Falso.poner("LATIDO", "pedidos-4", "pedidos-todos", None, {"coordinador": 4})
            for n in (1, 2, 3):
                Falso.traza("COORDINADOR", f"pedidos-{n}", None, coordinador=2 if Falso.mal == "elige-mal" else 3, eleccionMs=1)
    elif comando[:2] == ("docker", "start"):
        Falso.caidos.difference_update(comando[2:])
    elif comando[:2] == ("docker", "inspect"):
        return "healthy\n"
    else:
        Falso.modo = next((c.split("=")[1] for c in comando if c.startswith("MUTEX_MODE=")), "ricart")
    return ""


class ConGatewayFalso(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.servidor = Servidor(("127.0.0.1", 0), Falso)
        threading.Thread(target=cls.servidor.serve_forever, daemon=True).start()
        cls.tienda = comun.Tienda(f"http://127.0.0.1:{cls.servidor.server_port}", "una-pc")
        with mock.patch.object(comun, "administrador", lambda _: ("admin", "clave-larga")):
            cls.tienda.entrar()

    @classmethod
    def tearDownClass(cls):
        cls.servidor.shutdown()
        cls.servidor.server_close()

    def setUp(self):
        reloj = mock.Mock(wraps=comun.time, sleep=lambda _: None)
        for parche in (mock.patch.object(comun, "correr", docker_falso), mock.patch.object(comun, "time", reloj)):
            parche.start()
            self.addCleanup(parche.stop)

    def correr(self, prueba, mal=None):
        Falso.limpiar(mal)
        try:
            return prueba.una_vez(self.tienda)
        finally:
            self.assertEqual((Falso.traidores, Falso.perdida, Falso.caidos), (set(), False, set()),
                             "la prueba debe dejar el sistema como estaba")

    def test_pasan_con_un_sistema_correcto(self):
        metricas = set()
        for prueba in (p01_sobreventa, p02_mensajes_permiso, p03_marcas, p04_caida_coordinador, p05_vuelve_coordinador,
                       p06_traidor, p07_monto_distinto, p08_compra_repetida, p09_perdida, p10_sin_pc4,
                       c1_carga, c2_caida_inventario, s1_sesion):
            with self.subTest(prueba.__name__):
                self.tienda.medidas = []
                self.assertTrue(self.correr(prueba))
                self.assertEqual([m for m in self.tienda.medidas if not m["ok"]], [])
                metricas.update(m["metrica"] for m in self.tienda.medidas)
        self.assertEqual(metricas, {"M3 percentil 95", *(f"M{n}" for n in range(2, 14))})

    def test_detectan_el_defecto(self):
        for prueba, mal in ((p01_sobreventa, "sobreventa"), (p01_sobreventa, "dos-dentro"),
                            (p04_caida_coordinador, "elige-mal"),
                            (p02_mensajes_permiso, "falta-reply"), (p03_marcas, "marca"), (p06_traidor, "desacuerdo"),
                            (p07_monto_distinto, "sin-reembolso"), (p08_compra_repetida, "duplica"),
                            (p09_perdida, "dos-dentro"), (p10_sin_pc4, "pc4"),
                            (s1_sesion, "sin-permisos"), (s1_sesion, "ve-ajenos")):
            with self.subTest(prueba.__name__, mal=mal), self.assertRaises(comun.Falla):
                self.correr(prueba, mal)

    def test_un_coordinador_que_no_vuelve(self):
        with mock.patch.object(comun.Tienda.esperar_coordinador, "__defaults__", (0.1,)), self.assertRaises(comun.Falla):
            self.correr(p05_vuelve_coordinador, "no-vuelve")

    def test_no_se_pudo_probar_no_guarda_nada(self):
        with tempfile.TemporaryDirectory() as carpeta, mock.patch.object(comun, "RESULTADOS", pathlib.Path(carpeta)), \
                mock.patch.object(comun, "administrador", lambda _: ("admin", "clave-larga")), \
                mock.patch.object(sys, "argv", ["p", "--url", "http://127.0.0.1:9"]), \
                contextlib.redirect_stdout(io.StringIO()), self.assertRaises(SystemExit) as salida:
            comun.ejecutar("P2", "x", p02_mensajes_permiso.una_vez)
        self.assertEqual(salida.exception.code, 2)


    def test_guarda_la_medicion_aunque_falle(self):
        Falso.limpiar("duplica")
        with tempfile.TemporaryDirectory() as carpeta, mock.patch.object(comun, "RESULTADOS", pathlib.Path(carpeta)), \
                mock.patch.object(comun, "RAIZ", pathlib.Path(carpeta)), \
                mock.patch.object(comun, "administrador", lambda _: ("admin", "clave-larga")), \
                mock.patch.object(sys, "argv", ["p", "--url", self.tienda.url]), \
                contextlib.redirect_stdout(io.StringIO()), self.assertRaises(SystemExit) as salida:
            try:
                comun.ejecutar("P8", "x", p08_compra_repetida.una_vez)
            finally:
                grupos = resumen.leer(pathlib.Path(carpeta))
        self.assertEqual(salida.exception.code, 1)
        self.assertEqual(grupos["M4", "P8", "una-pc", "pedidos"][0][1]["ok"], "no")

    def test_fechas_de_java(self):
        self.assertAlmostEqual(comun.segundos("2027-01-02T15:04:05.123456789Z") - comun.segundos("2027-01-02T15:04:04Z"), 1.123457, 5)


class Resumen(unittest.TestCase):
    def test_mediana_minimo_y_maximo(self):
        with tempfile.TemporaryDirectory() as carpeta:
            ruta = pathlib.Path(carpeta)
            filas = "".join(f"P9,{i},una-pc,abc,M10,{v},ms,,si\n" for i, v in enumerate((30, 10, 20.5), 1))
            (ruta / "a.csv").write_text(",".join(comun.COLUMNAS) + "\n" + filas + "P2,1,una-pc,abc,M9,6,mensajes,6,si\n")
            texto = resumen.tabla(resumen.leer(ruta))
        self.assertIn("| M10 | P9 | una-pc | 3 | 20.5 | 10 | 30 | ms |  |  | abc |", texto)
        self.assertIn("| M9 | P2 | una-pc | 1 | 6 | 6 | 6 | mensajes | 6 | 1 de 1 | abc |", texto)
        self.assertLess(texto.index("| M9 "), texto.index("| M10 "))


if __name__ == "__main__":
    unittest.main()
