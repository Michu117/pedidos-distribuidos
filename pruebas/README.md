# Pruebas y mediciones

Python 3.9 o superior, sin instalar nada. En 4 PCs se ejecutan desde **pc1**.

```bash
python3 pruebas/todas.py                          # M1 y las diez pruebas, una vez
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
| `NO SE PUDO PROBAR` | 2 | Falta una parte del sistema. No se guarda nada |

| Script | Qué comprueba | Necesita |
|---|---|---|
| `p01_sobreventa.py` | 20 compras de la última unidad, con `ninguno` y con `ricart` | En una PC cambia el modo solo; en cuatro, lo pide |
| `p02_mensajes_permiso.py` | 6 mensajes por permiso | `MUTEX_MODE=ricart` |
| `p03_marcas.py` | Marcas de Lamport de cada respuesta | |
| `p04_caida_coordinador.py` | `pedidos-3` coordina y termina lo que quedó a medias | `MUTEX_MODE=ricart` |
| `p05_vuelve_coordinador.py` | `pedidos-4` vuelve a coordinar | |
| `p06_traidor.py` | Cada validador como traidor | |
| `p07_monto_distinto.py` | Cobro distinto: rechazo, reembolso y stock devuelto | |
| `p08_compra_repetida.py` | La misma compra dos veces crea un pedido | |
| `p09_perdida.py` | 20 % de pérdida entre nodos de Pedidos | `MUTEX_MODE=ricart` |
| `p10_sin_pc4.py` | La tienda vende sin pc4 | |
| `m01_contenedores.py` | M1 | |
| `m14_m17_consenso.py` | M14 a M17: 40 casos con traidor y 10 sin traidor | |

En una PC, las caídas se provocan solas con `docker kill`. En cuatro, el script avisa qué apagar en pc4 y espera a verlo caído.

Los CSV de `resultados/` salen de ejecuciones reales. No se editan ni se rellenan a mano.
