"""M1: contenedores sanos. En una PC cuenta con docker compose; en cuatro usa deploy/revisar_red.sh."""
import json
import re
import subprocess
import sys

from comun import RAIZ, NoDisponible, argumentos, correr, guardar

ESPERADOS = 19  # rabbitmq-init termina solo y no se cuenta


def en_una_pc():
    lineas = correr("docker", "compose", "ps", "--all", "--format", "json").strip()
    contenedores = json.loads(lineas) if lineas.startswith("[") else [json.loads(x) for x in lineas.splitlines()]
    sanos = {c["Service"] for c in contenedores if c["Health"] == "healthy"}
    for c in contenedores:
        if c["Service"] not in sanos | {"rabbitmq-init"}:
            print(f"  {c['Service']}: {c['Status']}")
    return len(sanos), ESPERADOS


def en_cuatro(red):
    salida = subprocess.run(["bash", "deploy/revisar_red.sh", red], cwd=RAIZ, capture_output=True, text=True)
    print(salida.stdout, salida.stderr)
    cuenta = re.search(r"(\d+) de (\d+)", salida.stdout)
    if not cuenta:
        raise NoDisponible("revisar_red.sh no dio un resultado")
    return int(cuenta[1]), int(cuenta[2])


if __name__ == "__main__":
    a = argumentos(__doc__).parse_args()
    filas = []
    try:
        for i in range(1, a.repeticiones + 1):
            sanos, total = en_una_pc() if a.escenario == "una-pc" else en_cuatro(a.escenario)
            print(f"  {i}. {sanos} de {total}")
            filas.append({"prueba": "M1", "repeticion": i, "metrica": "M1", "valor": sanos,
                          "unidad": "contenedores" if a.escenario == "una-pc" else "comprobaciones",
                          "esperado": total, "ok": sanos == total})
    except NoDisponible as e:
        sys.exit(f"NO SE PUDO MEDIR: {e}")
    if not a.sin_guardar:
        guardar("m01", a.escenario, filas)
    bien = all(f["ok"] for f in filas)
    print("OK" if bien else "FALLA")
    sys.exit(0 if bien else 1)
