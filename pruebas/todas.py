"""Corre M1, las diez pruebas, C1, C2 y S1, una tras otra, y dice cuales pasaron. Acepta los mismos argumentos."""
import pathlib
import subprocess
import sys

TEXTO = {0: "OK", 1: "FALLA", 2: "NO SE PUDO PROBAR"}

if __name__ == "__main__":
    aqui = pathlib.Path(__file__).parent
    codigos = {}
    for script in [aqui / "m01_contenedores.py", *sorted(aqui.glob("p[01]*.py")), *sorted(aqui.glob("c[12]*.py")),
                   aqui / "s1_sesion.py"]:
        codigos[script.stem] = subprocess.run([sys.executable, script, *sys.argv[1:]]).returncode
        print(flush=True)
    for nombre, codigo in codigos.items():
        print(f"{nombre:28} {TEXTO.get(codigo, codigo)}")
    sys.exit(max(codigos.values()))
