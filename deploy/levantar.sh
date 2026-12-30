#!/usr/bin/env bash
# Levanta en esta PC su parte del sistema (docker-compose.distribuido.yml).
#
#   deploy/levantar.sh <tailscale|router>                 construye y levanta
#   deploy/levantar.sh <tailscale|router> <comando...>    otro comando de compose: ps, logs -f, down
#   deploy/levantar.sh <tailscale|router> build           solo construir, por ejemplo con internet
#                                                         antes de ir a una red sin salida
#
# Lee .env.distribuido (claves), .env.tailscale o .env.router (IP de las PCs) y .env.pc (cual es esta).
# Orden de arranque: pc1, pc3, pc2, pc4.
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"

uso() { echo "Uso: deploy/levantar.sh <tailscale|router> [comando de docker compose...]" >&2; exit 2; }

[[ $# -ge 1 ]] || uso
RED="$1"; shift
[[ "$RED" == tailscale || "$RED" == router ]] || uso

ENV_CLAVES="$DIR_ENV/.env.distribuido"
ENV_RED="$DIR_ENV/.env.$RED"
ENV_PC="$DIR_ENV/.env.pc"
exigir_archivo "$ENV_CLAVES"
exigir_archivo "$ENV_PC"
declare -A IP
leer_ips "$ENV_RED"

PC="$(leer_var "$ENV_PC" PC)"
[[ "$PC" =~ ^pc[1-4]$ ]] || error "PC='$PC' en $ENV_PC no es valido: usa pc1, pc2, pc3 o pc4"
export MI_IP="${IP[$PC]}"

if [[ $# -eq 0 ]]; then
  # Docker solo puede publicar puertos en una IP que esta PC tenga
  tengo_ip "$MI_IP" || error "esta PC no tiene la IP $MI_IP de $PC: revisa .env.pc, $ENV_RED y que la red este conectada"
  grep -q '=cambiar_' "$ENV_CLAVES" && error "cambia las claves de ejemplo de $ENV_CLAVES (iguales en las 4 PCs)"
  set -- up -d --build
fi

echo "$GUION: $PC, red $RED, IP $MI_IP: docker compose $*" >&2
exec docker compose -f "$RAIZ/docker-compose.distribuido.yml" --project-directory "$RAIZ" \
  --env-file "$ENV_CLAVES" --env-file "$ENV_RED" --profile "$PC" "$@"
