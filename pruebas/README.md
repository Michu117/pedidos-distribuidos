# Pruebas y mediciones

Python 3.9 o superior, sin instalar nada. En 4 PCs se ejecutan desde **pc1**.

```bash
python3 pruebas/todas.py                          # M1, las diez pruebas, C1, C2 y S1, una vez
python3 pruebas/todas.py --repeticiones 10        # lo mismo para el informe: tarda bastante
python3 pruebas/p06_traidor.py --repeticiones 10
python3 pruebas/m14_m17_consenso.py --escenario router
python3 pruebas/resumen.py                        # junta los CSV en resultados/RESUMEN.md
python3 -m unittest discover -s pruebas           # prueba los propios scripts, sin Docker
```

`--escenario` es `una-pc` (por defecto), `tailscale` o `router`. Con `--sin-guardar` no se escribe el CSV.

Cada prueba termina con:

| Texto | Salida | Significado |
|---|---|---|
| `OK` | 0 | Se probó y dio lo esperado |
| `FALLA` | 1 | Se probó y no dio lo esperado. También se guarda |
| `NO SE PUDO PROBAR` | 2 | Falta una parte del sistema. Se guardan solo las repeticiones anteriores |

| Script | Qué comprueba | Necesita |
|---|---|---|
| `p01_sobreventa.py` | 20 compras de la última unidad, con `ninguno` y con `ricart`. M7 y M8 | En una PC cambia el modo solo; en cuatro, lo pide |
| `p02_mensajes_permiso.py` | 6 mensajes por permiso. M9 y M10 | `MUTEX_MODE=ricart` |
| `p03_marcas.py` | Marcas de Lamport de cada respuesta. M6 | |
| `p04_caida_coordinador.py` | `pedidos-3` coordina y termina lo que quedó a medias. M11, M12 y M13 | `MUTEX_MODE=ricart` |
| `p05_vuelve_coordinador.py` | `pedidos-4` vuelve a coordinar. M12 | |
| `p06_traidor.py` | Cada validador como traidor | |
| `p07_monto_distinto.py` | Cobro distinto: rechazo, reembolso y stock devuelto | |
| `p08_compra_repetida.py` | 20 compras enviadas dos veces crean 20 pedidos. M4 | |
| `p09_perdida.py` | 20 % de pérdida entre nodos de Pedidos. M10 | `MUTEX_MODE=ricart` |
| `p10_sin_pc4.py` | La tienda vende sin pc4 | |
| `c1_carga.py` | 100 pedidos con 1, 5 y 20 clientes. M2 y M3 | |
| `c2_caida_inventario.py` | Inventario apagado 10 s con pedidos en curso. M5 | En cuatro, se apaga a mano en pc2 |
| `c3_caida_servicios.py` | Se apaga cada contenedor, uno por uno: el resto responde y ningún pedido queda a medias | Solo en una PC. No va en `todas.py` |
| `s1_sesion.py` | Permisos sin sesión, de cliente y de administrador. Cada cliente ve solo lo suyo. En una PC, además, se compra con `usuarios` apagado | Crea dos cuentas de prueba en cada repetición |
| `m6_orden.py archivo.csv` | M6 sobre un CSV descargado del Monitor | |
| `m01_contenedores.py` | M1 | |
| `m14_m17_consenso.py` | M14 a M17: 40 casos con traidor y 10 sin traidor | |

Los scripts entran con `ADMIN_USUARIO` y `ADMIN_CLAVE` de `.env`, o de `.env.distribuido` en cuatro PCs.

En una PC, las caídas se provocan solas con `docker kill`. En cuatro, el script avisa qué apagar en pc4 y espera a verlo caído.

Los CSV se guardan en una carpeta por escenario: `resultados/una-pc/`, `resultados/tailscale/` y `resultados/router/`. Salen de ejecuciones reales. No se editan ni se rellenan a mano.
