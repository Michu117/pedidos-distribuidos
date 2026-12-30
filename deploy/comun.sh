# Funciones que comparten levantar.sh y revisar_red.sh. No se ejecuta solo.

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# DEPLOY_ENV_DIR permite leer los .env desde otra carpeta
DIR_ENV="${DEPLOY_ENV_DIR:-$RAIZ}"
GUION="$(basename "$0")"

error() { echo "$GUION: $*" >&2; exit 2; }

# Valor de CLAVE en un archivo .env: ultima aparicion, sin comentario, comillas ni espacios.
leer_var() {
  local valor
  valor="$(grep -E "^[[:space:]]*$2[[:space:]]*=" "$1" | tail -n 1 | cut -d= -f2- || true)"
  valor="${valor%%#*}"
  printf '%s' "$valor" | tr -d "\"' \t\r"
}

exigir_archivo() {
  [[ -f "$1" ]] || error "falta $1: copialo de $(basename "$1").example y editalo"
}

es_ipv4() { [[ "$1" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]]; }

# Lee PC1_IP a PC4_IP en el arreglo IP. Exige cuatro direcciones distintas.
leer_ips() {
  local pc valor vistas=" "
  exigir_archivo "$1"
  for pc in pc1 pc2 pc3 pc4; do
    valor="$(leer_var "$1" "${pc^^}_IP")"
    es_ipv4 "$valor" || error "${pc^^}_IP='$valor' en $1 no es una IPv4"
    [[ "$vistas" != *" $valor "* ]] || error "la IP $valor esta repetida en $1"
    vistas+="$valor "
    IP[$pc]="$valor"
  done
}

# Verdadero si esta PC tiene la IP. En Windows (Git Bash) no existe el comando ip.
tengo_ip() {
  if command -v ip >/dev/null 2>&1; then
    ip -o -4 addr show | grep -qF " $1/"
  elif command -v ipconfig >/dev/null 2>&1; then
    ipconfig | tr -d '\r' | grep -qE "[: ]${1//./\\.}\$"
  else
    ifconfig | grep -qF "inet $1 "
  fi
}
