# Desplegar en 4 PCs

| PC | Qué corre | Puertos |
|---|---|---|
| pc1 | RabbitMQ, Redis, gateway, monitor, `pedidos-1`, `validacion-1` | 5672, 15672, 6379, 8080, 8140, 8101, 8111 |
| pc2 | Inventario y su base, `pedidos-2`, `validacion-2` | 8120, 8102, 8112 |
| pc3 | Pagos y su base, base de Pedidos, `pedidos-3`, `validacion-3` | 8130, 5433, 8103, 8113 |
| pc4 | `pedidos-4`, `validacion-4` | 8104, 8114 |

## Preparar cada PC (una vez)

En Windows, con Docker Desktop abierto y desde Git Bash. En la raíz del repositorio:

```bash
cp .env.distribuido.example .env.distribuido   # claves: iguales en las 4
cp .env.tailscale.example .env.tailscale       # IP de las 4 con Tailscale
cp .env.router.example .env.router             # IP de las 4 con el router
cp .env.pc.example .env.pc                     # PC=pc1, pc2, pc3 o pc4
```

Los tres primeros se llenan en una PC y se pasan a las demás. Solo `.env.pc` cambia en cada una. Ninguno se sube al repositorio.

Si esa PC tenía levantado el modo de una PC, apágalo antes con `docker compose down`.

## Levantar

En este orden, y en cada PC: **pc1, pc3, pc2, pc4**.

```bash
deploy/levantar.sh tailscale     # a distancia
deploy/levantar.sh router        # en persona
```

Desde cualquiera de las cuatro:

```bash
deploy/revisar_red.sh router
```

Debe terminar en `Todo OK: 20 de 20`. La tienda queda en `http://<IP de pc1>:8080`.

Otros comandos: `deploy/levantar.sh router ps`, `logs -f pagos`, `down` (apagar) y `down -v` (apagar y borrar los datos de esa PC).

## Con el router

1. Construye las imágenes antes, con internet, en cada PC: `deploy/levantar.sh router build`. El router puede no tener salida.
2. Conecta las PCs por cable y reserva en el router una IP para cada una.
3. Comprueba la IP con `ip -4 addr` o `ipconfig` y ponla en `.env.router`.
4. Abre en el firewall los puertos de la tabla. En Windows, marca la red como privada.
5. En esa red, levanta sin construir de nuevo: `deploy/levantar.sh router up -d --no-build`.
