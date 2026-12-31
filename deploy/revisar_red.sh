#!/usr/bin/env bash
# Revisa las 4 PCs desde esta: si se alcanzan, si sus puertos abren y si cada servicio responde
# GET /health. Muestra OK o FALLA y explica cada fallo. Sale con 0 solo si todo esta OK.
#
#   deploy/revisar_red.sh <tailscale|router>
set -uo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"

[[ $# -eq 1 && ( "$1" == tailscale || "$1" == router ) ]] || {
  echo "Uso: deploy/revisar_red.sh <tailscale|router>" >&2; exit 2; }
RED="$1"
declare -A IP CAIDA
leer_ips "$DIR_ENV/.env.$RED"

# nombre|pc|puerto|health (si o no)
COMPONENTES=(
  "rabbitmq|pc1|5672|no"
  "rabbitmq (panel)|pc1|15672|no"
  "redis|pc1|6379|no"
  "gateway|pc1|8080|si"
  "monitor|pc1|8140|si"
  "pedidos-1|pc1|8101|si"
  "validacion-1|pc1|8111|si"
  "inventario|pc2|8120|si"
  "pedidos-2|pc2|8102|si"
  "validacion-2|pc2|8112|si"
  "pagos|pc3|8130|si"
  "usuarios|pc3|8150|si"
  "base de pedidos|pc3|5433|no"
  "pedidos-3|pc3|8103|si"
  "validacion-3|pc3|8113|si"
  "pedidos-4|pc4|8104|si"
  "validacion-4|pc4|8114|si"
)

TOTAL=0
FALLOS=()

fila() {  # prueba, destino, resultado
  TOTAL=$((TOTAL + 1))
  printf '%-28s %-22s %s\n' "$1" "$2" "$3"
}

responde_ping() {
  if [[ "$RED" == tailscale ]] && command -v tailscale >/dev/null 2>&1; then
    tailscale ping --until-direct=false -c 1 --timeout 3s "$1" >/dev/null 2>&1
  elif [[ "$(uname -s)" == MINGW* || "$(uname -s)" == MSYS* ]]; then
    ping -n 1 -w 2000 "$1" >/dev/null 2>&1
  else
    ping -c 1 -W 2 "$1" >/dev/null 2>&1
  fi
}

echo "Red: $RED"
echo
printf '%-28s %-22s %s\n' PRUEBA DESTINO RESULTADO
for pc in pc1 pc2 pc3 pc4; do
  if tengo_ip "${IP[$pc]}"; then
    fila "$pc" "${IP[$pc]}" "OK (esta PC)"
  elif responde_ping "${IP[$pc]}"; then
    fila "$pc" "${IP[$pc]}" OK
  else
    fila "$pc" "${IP[$pc]}" FALLA
    CAIDA[$pc]=1
    if [[ "$RED" == tailscale ]]; then
      FALLOS+=("$pc no responde: revisa que tenga 'tailscale up', que este en la misma red de Tailscale y que su IP sea la de 'tailscale ip -4'")
    else
      FALLOS+=("$pc no responde al ping: revisa el cable, la IP que le da el router y su firewall")
    fi
  fi
done

for c in "${COMPONENTES[@]}"; do
  IFS='|' read -r nombre pc puerto health <<<"$c"
  destino="${IP[$pc]}:$puerto"
  if [[ "$health" == no ]]; then
    if timeout 3 bash -c "exec 3<>/dev/tcp/${IP[$pc]}/$puerto" 2>/dev/null; then
      fila "$nombre ($pc)" "$destino" OK
      continue
    fi
    codigo=000
  else
    codigo="$(curl -s -o /dev/null --connect-timeout 3 -m 6 -w '%{http_code}' "http://$destino/health" 2>/dev/null)"
    if [[ "$codigo" == 200 ]]; then
      fila "$nombre ($pc)" "$destino" OK
      continue
    fi
  fi
  fila "$nombre ($pc)" "$destino" FALLA
  if [[ -n "${CAIDA[$pc]:-}" ]]; then
    FALLOS+=("$nombre: $pc no se alcanza; resuelve eso primero")
  elif [[ "$codigo" == 503 ]]; then
    FALLOS+=("$nombre: arranco, pero no llega a RabbitMQ (${IP[pc1]}:5672) o todavia no lee sus colas")
  elif [[ "$codigo" == 000 ]]; then
    FALLOS+=("$nombre: nadie responde en $destino; ejecuta deploy/levantar.sh $RED en $pc o abre el puerto en su firewall")
  else
    FALLOS+=("$nombre: /health respondio HTTP $codigo; mira 'docker logs' en $pc")
  fi
done

echo
if [[ ${#FALLOS[@]} -eq 0 ]]; then
  echo "Todo OK: $TOTAL de $TOTAL"
  exit 0
fi
echo "$((TOTAL - ${#FALLOS[@]})) de $TOTAL en OK. Fallos:"
printf '  - %s\n' "${FALLOS[@]}"
exit 1
