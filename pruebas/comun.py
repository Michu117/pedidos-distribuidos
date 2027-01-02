"""Lo que comparten los scripts de pruebas/: llamadas al gateway, caidas, y el CSV de resultados.

Solo usa la biblioteca estandar de Python 3.9 o superior. En 4 PCs se ejecutan desde pc1, porque
`desde` se compara con la hora en que el Monitor, que esta en pc1, recibio cada mensaje.
"""
import argparse
import csv
import datetime
import io
import json
import pathlib
import re
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor

RAIZ = pathlib.Path(__file__).resolve().parent.parent
RESULTADOS = RAIZ / "pruebas" / "resultados"
COLUMNAS = ["prueba", "repeticion", "escenario", "commit", "metrica", "valor", "unidad", "esperado", "ok"]
FINALES = ("CONFIRMADO", "RECHAZADO")
PEDIDOS = [f"pedidos-{n}" for n in range(1, 5)]
VALIDADORES = [f"validacion-{n}" for n in range(1, 5)]


class NoDisponible(Exception):
    """Falta una parte del sistema: la prueba no se pudo hacer, que no es lo mismo que fallar."""


class RespuestaHttp(NoDisponible):
    def __init__(self, texto, codigo):
        super().__init__(texto)
        self.codigo = codigo


class Falla(Exception):
    """La prueba se hizo y el resultado no es el esperado."""


def exigir(condicion, texto):
    if not condicion:
        raise Falla(texto)


# ---------------------------------------------------------------- Sistema bajo prueba

class Tienda:
    def __init__(self, url, escenario):
        self.url = url.rstrip("/")
        self.escenario = escenario
        self.medidas = []
        self.cookie = None

    def medir(self, metrica, valor, unidad, esperado="", ok=True, caso=None, repeticion=None):
        """Anota una medicion de docs/MEDICION.md. Se guarda aunque despues la prueba falle."""
        self.medidas.append({"prueba": caso, "repeticion": repeticion, "metrica": metrica, "valor": valor,
                             "unidad": unidad, "esperado": esperado, "ok": bool(ok)})

    def entrar(self, usuario=None, clave=None):
        """Abre la sesion con la que van las demas peticiones. Sin datos, la del administrador."""
        if usuario is None:
            usuario, clave = administrador(self.escenario)
        self.credenciales = usuario, clave
        self.abrir_sesion("entrar")
        return self

    def registrar(self, usuario, clave):
        self.credenciales = usuario, clave
        self.abrir_sesion("registro")
        return self

    def abrir_sesion(self, como):
        usuario, clave = self.credenciales
        with self.enviar("POST", f"/usuarios/{como}", {"usuario": usuario, "clave": clave}) as r:
            self.cookie = r.headers["Set-Cookie"].split(";")[0]

    def enviar(self, metodo, ruta, cuerpo=None, encabezados=None):
        datos = None if cuerpo is None else json.dumps(cuerpo).encode()
        peticion = urllib.request.Request(self.url + "/api" + ruta, datos, method=metodo, headers={
            "Accept": "*/*", "Content-Type": "application/json", **({"Cookie": self.cookie} if self.cookie else {}),
            **(encabezados or {})})
        try:
            return urllib.request.urlopen(peticion, timeout=20)
        except urllib.error.HTTPError as e:
            e.close()
            raise RespuestaHttp(f"{metodo} {ruta} respondio HTTP {e.code}", e.code) from e
        except OSError as e:
            raise NoDisponible(f"{metodo} {ruta} no responde: {e}") from e

    def pedir(self, metodo, ruta, cuerpo=None, encabezados=None, texto=False):
        try:
            with self.enviar(metodo, ruta, cuerpo, encabezados) as r:
                contenido = r.read().decode()
        except OSError as e:
            raise NoDisponible(f"{metodo} {ruta} no responde: {e}") from e
        try:
            return contenido if texto else json.loads(contenido)
        except ValueError as e:
            raise NoDisponible(f"{metodo} {ruta} no devolvio JSON") from e

    # Compras
    def comprar(self, producto, cantidad=1, metodo="tarjeta-ok", clave=None):
        return self.pedir("POST", "/pedidos", {"items": [{"productoId": producto, "cantidad": cantidad}],
                                               "metodo": metodo}, {"Idempotency-Key": clave or uuid.uuid4().hex})["pedidoId"]

    def comprar_a_la_vez(self, cuantas, producto, **opciones):
        with ThreadPoolExecutor(cuantas) as hilos:
            return list(hilos.map(lambda _: self.comprar(producto, **opciones), range(cuantas)))

    def esperar_final(self, pedidos, limite=60):
        """Espera a que todos lleguen a CONFIRMADO o RECHAZADO. Devuelve {id: pedido}."""
        finales, fin = {}, time.monotonic() + limite
        while True:
            for p in pedidos:
                if p not in finales:
                    pedido = self.pedir("GET", f"/pedidos/{p}")
                    if pedido["estado"] in FINALES:
                        finales[p] = pedido
            if len(finales) == len(set(pedidos)):
                return finales
            exigir(time.monotonic() < fin, f"{len(set(pedidos)) - len(finales)} de {len(set(pedidos))} "
                                           f"pedidos sin terminar despues de {limite} s")
            time.sleep(0.2)

    # Inventario
    def producto(self):
        productos = self.pedir("GET", "/productos")
        if not productos:
            raise NoDisponible("GET /productos no devolvio productos")
        return productos[0]["id"]

    def disponible(self, producto):
        return next(p["disponible"] for p in self.pedir("GET", "/productos") if p["id"] == producto)

    def reiniciar(self, producto, stock):
        self.pedir("POST", f"/productos/{producto}/reiniciar", {"stock": stock})

    # Fallas
    def red(self, procesos, perdida=0.0, retraso_ms=0):
        for p in procesos:
            self.pedir("POST", "/monitor/fallas",
                       {"proceso": p, "tipo": "CTRL_RED", "perdida": perdida, "retrasoMs": retraso_ms}, texto=True)
        time.sleep(0.5)  # la orden viaja por RabbitMQ

    def traidor(self, proceso, activo):
        self.pedir("POST", "/monitor/fallas", {"proceso": proceso, "tipo": "CTRL_TRAIDOR", "activo": activo}, texto=True)
        time.sleep(0.5)

    # Monitor
    def nodos(self):
        return {n["proceso"]: n for n in self.pedir("GET", "/monitor/nodos")}

    def esperar_nodos(self, condicion, que, limite=60):
        fin = time.monotonic() + limite
        while not condicion(self.nodos()):
            exigir(time.monotonic() < fin, f"despues de {limite} s: {que}")
            time.sleep(0.5)

    def exportar(self, **filtros):
        time.sleep(1)  # que el Monitor termine de recibir
        texto = self.pedir("GET", "/monitor/exportar?" + urllib.parse.urlencode(filtros), texto=True)
        mensajes = leer_csv(io.StringIO(texto))
        if not mensajes:
            raise NoDisponible("el Monitor no exporto ningun mensaje")
        return mensajes

    # Caidas de verdad. El Monitor solo sabe si cae un nodo de Pedidos, que es quien manda latidos
    def apagar(self, *procesos):
        if self.escenario == "una-pc":
            docker("kill", *procesos)
        else:
            print(f"  >> Desconecta pc4 o ejecuta ahi: docker kill {' '.join(procesos)}", flush=True)
        de_pedidos = [p for p in procesos if p in PEDIDOS]
        self.esperar_nodos(lambda n: all(n[p]["estado"] == "caido" for p in de_pedidos),
                           f"{', '.join(de_pedidos)} no aparece caido", 180)

    def encender(self, *procesos):
        if self.escenario == "una-pc":
            docker("start", *procesos)
            esperar_sanos(*procesos)
        else:
            print(f"  >> Conecta pc4 o ejecuta ahi: docker start {' '.join(procesos)}", flush=True)
        de_pedidos = [p for p in procesos if p in PEDIDOS]
        self.esperar_nodos(lambda n: all(n[p]["estado"] == "vivo" for p in de_pedidos),
                           f"{', '.join(de_pedidos)} no vuelve", 240)

    def esperar_coordinador(self, numero, limite=40):
        """Todos los nodos de Pedidos vivos reconocen al mismo coordinador."""
        def listo(nodos):
            vivos = [nodos[p] for p in PEDIDOS if nodos[p]["estado"] == "vivo"]
            return vivos and all(n["coordinador"] == numero for n in vivos)
        self.esperar_nodos(listo, f"los nodos vivos no reconocen a pedidos-{numero} como coordinador", limite)

    def modo(self, mutex):
        """Reinicia los nodos de Pedidos con otro MUTEX_MODE. Con None vuelve al de .env."""
        if self.escenario == "una-pc":
            prefijo = [] if mutex is None else ["env", f"MUTEX_MODE={mutex}"]
            correr(*prefijo, "docker", "compose", "up", "-d", "--no-deps", "--wait", *PEDIDOS)
        elif mutex is not None:
            input(f"  >> En las 4 PCs: MUTEX_MODE={mutex} deploy/levantar.sh {self.escenario} up -d --no-build   "
                  "Cuando terminen, pulsa Enter")
        if mutex is not None:
            time.sleep(5)  # los 4 s de ingreso: antes, el Monitor aun recuerda al coordinador anterior
            self.esperar_coordinador(4, 60)


def correr(*comando):
    r = subprocess.run(comando, cwd=RAIZ, capture_output=True, text=True)
    if r.returncode:
        raise NoDisponible(f"fallo '{' '.join(comando)}': {r.stderr.strip()[-300:]}")
    return r.stdout


def docker(*argumentos):
    return correr("docker", *argumentos)


def esperar_sanos(*contenedores, limite=90):
    fin = time.monotonic() + limite
    while set(docker("inspect", "-f", "{{.State.Health.Status}}", *contenedores).split()) != {"healthy"}:
        exigir(time.monotonic() < fin, f"{', '.join(contenedores)} no arranca en {limite} s")
        time.sleep(0.5)


def ahora():
    return datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")


def segundos(fecha):
    """Una fechaHora o recibidoEn en segundos. Java escribe hasta 9 decimales y Python lee 6."""
    entero, _, decimales = fecha.rstrip("Z").partition(".")
    instante = datetime.datetime.fromisoformat(entero).replace(tzinfo=datetime.timezone.utc)
    return instante.timestamp() + float(f"0.{decimales or 0}")


def leer_csv(archivo):
    """Mensajes del CSV del Monitor (o de pruebas/ejemplo.csv), con lamport como numero y datos como dict."""
    return [{**m, "lamport": int(m["lamport"]), "datos": json.loads(m["datos"] or "{}")} for m in csv.DictReader(archivo)]


def trazas(mensajes, evento):
    return [{**m, "detalle": m["datos"]["detalle"]} for m in mensajes
            if m["tipo"] == "TRAZA" and m["datos"].get("evento") == evento]


# ---------------------------------------------------------------- Ejecucion y resultados

def argumentos(descripcion, repeticiones=1):
    a = argparse.ArgumentParser(description=descripcion)
    a.add_argument("--escenario", choices=["una-pc", "tailscale", "router"], default="una-pc")
    a.add_argument("--repeticiones", type=int, default=repeticiones)
    a.add_argument("--url", help="direccion del gateway; si falta, se averigua segun el escenario")
    a.add_argument("--sin-guardar", action="store_true", help="no escribir el CSV en pruebas/resultados")
    return a


def direccion(escenario):
    if escenario == "una-pc":
        salida = correr("docker", "compose", "port", "gateway", "8080").strip()
        puerto = salida.rsplit(":", 1)[-1]
        if not puerto.isdigit():
            raise NoDisponible("el gateway no esta en marcha: docker compose up -d --build")
        return f"http://{salida.rsplit(':', 1)[0].replace('0.0.0.0', '127.0.0.1')}:{puerto}"
    archivo = RAIZ / f".env.{escenario}"
    ip = re.search(r"^PC1_IP=\s*([\d.]+)", archivo.read_text(), re.M) if archivo.exists() else None
    if not ip:
        raise NoDisponible(f"falta PC1_IP en {archivo.name}")
    return f"http://{ip[1]}:8080"


def administrador(escenario):
    """Usuario y clave de la cuenta de administrador, del mismo archivo que uso el despliegue."""
    archivo = RAIZ / (".env" if escenario == "una-pc" else ".env.distribuido")
    texto = archivo.read_text() if archivo.exists() else ""
    valores = [re.search(rf"^{v}=(.+)$", texto, re.M) for v in ("ADMIN_USUARIO", "ADMIN_CLAVE")]
    if not all(valores):
        raise NoDisponible(f"faltan ADMIN_USUARIO y ADMIN_CLAVE en {archivo.name}")
    return tuple(v[1].strip() for v in valores)


def commit():
    try:
        return correr("git", "rev-parse", "--short", "HEAD").strip() + (
            "-con-cambios" if correr("git", "status", "--porcelain", "-uno").strip() else "")
    except (NoDisponible, OSError):
        return ""


def guardar(nombre, escenario, filas):
    """filas: dicts con prueba, repeticion, metrica, valor, unidad, esperado y ok (bool)."""
    carpeta = RESULTADOS / escenario   # una carpeta por escenario: una-pc, tailscale o router
    carpeta.mkdir(parents=True, exist_ok=True)
    ruta = carpeta / f"{nombre}_{escenario}_{datetime.datetime.now():%Y%m%d-%H%M%S}.csv"
    version = commit()
    with ruta.open("w", newline="", encoding="utf-8") as f:
        salida = csv.DictWriter(f, COLUMNAS, lineterminator="\n")
        salida.writeheader()
        for fila in filas:
            salida.writerow({**fila, "escenario": escenario, "commit": version, "ok": "si" if fila["ok"] else "no"})
    print(f"Guardado en {ruta.relative_to(RAIZ)}")


def ejecutar(prueba, descripcion, una_vez, juntas=False):
    """Corre una prueba. una_vez(tienda) devuelve un texto o lanza Falla.

    Con juntas=True se llama una sola vez, con el numero de repeticiones, y ella las reparte.
    Sale con 0 si paso, 1 si fallo y 2 si no se pudo hacer. Una repeticion que no se pudo hacer no se
    guarda; las anteriores, si.
    """
    a = argumentos(f"{prueba}: {descripcion}").parse_args()
    print(f"{prueba}: {descripcion} ({a.escenario})")
    filas, imposible = [], False
    try:
        tienda = Tienda(a.url or direccion(a.escenario), a.escenario).entrar()
        for i in range(1, 2 if juntas else a.repeticiones + 1):
            tienda.medidas = []
            try:
                texto = una_vez(tienda, a.repeticiones) if juntas else una_vez(tienda)
                print(f"  {i}. bien: {texto}", flush=True)
                paso = True
            except Falla as e:
                print(f"  {i}. mal: {e}", flush=True)
                paso = False
            filas.append({"prueba": prueba, "repeticion": i, "metrica": "resultado", "valor": int(paso),
                          "unidad": "paso", "esperado": 1, "ok": paso})
            filas += [{**m, "prueba": m["prueba"] or prueba, "repeticion": m["repeticion"] or i} for m in tienda.medidas]
    except NoDisponible as e:
        print(f"NO SE PUDO PROBAR: {e}")
        imposible = True
    if filas and not a.sin_guardar:
        guardar(prueba.lower(), a.escenario, filas)
    if imposible:
        sys.exit(2)
    resultados = [f["ok"] for f in filas if f["metrica"] == "resultado"]
    print(f"{'OK' if all(resultados) else 'FALLA'}: {sum(resultados)} de {len(resultados)}")
    sys.exit(0 if all(resultados) else 1)
