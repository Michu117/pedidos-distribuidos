# Resumen de resultados

Lo genera `python3 pruebas/resumen.py` a partir de los CSV de esta carpeta. No se edita a mano.

| Métrica | Prueba | Escenario | Casos | Mediana | Mínimo | Máximo | Unidad | Esperado | Cumplen | Commit |
|---|---|---|---:|---:|---:|---:|---|---|---:|---|
| M1 | M1 | una-pc | 10 | 19 | 19 | 19 | contenedores | 19 | 10 de 10 | e70db1e |
| M2 | C1-01-clientes | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M2 | C1-05-clientes | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M2 | C1-20-clientes | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M3 | C1-01-clientes | una-pc | 1000 | 59 | 43 | 242 | ms |  |  | e70db1e |
| M3 | C1-05-clientes | una-pc | 1000 | 101 | 49 | 723 | ms |  |  | e70db1e |
| M3 | C1-20-clientes | una-pc | 1000 | 309.5 | 108 | 950 | ms |  |  | e70db1e |
| M3 percentil 95 | C1-01-clientes | una-pc | 10 | 102.7 | 91 | 128.2 | ms |  |  | e70db1e |
| M3 percentil 95 | C1-05-clientes | una-pc | 10 | 176.65 | 115 | 619.1 | ms |  |  | e70db1e |
| M3 percentil 95 | C1-20-clientes | una-pc | 10 | 577.95 | 349.9 | 779.7 | ms |  |  | e70db1e |
| M4 | P8 | una-pc | 10 | 0 | 0 | 0 | pedidos | 0 | 10 de 10 | e70db1e |
| M5 | C2 | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M6 | P3 | una-pc | 10 | 0 | 0 | 0 | errores | 0 | 10 de 10 | e70db1e |
| M6 | P9 | una-pc | 10 | 0 | 0 | 0 | errores | 0 | 10 de 10 | e70db1e |
| M7 | P1-ninguno | una-pc | 10 | 9.5 | 5 | 19 | unidades |  |  | e70db1e |
| M7 | P1-ricart | una-pc | 10 | 0 | 0 | 0 | unidades | 0 | 10 de 10 | e70db1e |
| M8 | P1-ricart | una-pc | 10 | 1 | 1 | 1 | nodos | 1 | 10 de 10 | e70db1e |
| M9 | P2 | una-pc | 40 | 6 | 6 | 6 | mensajes | 6 | 40 de 40 | e70db1e |
| M9 | P9 | una-pc | 100 | 8 | 6 | 14 | mensajes |  |  | e70db1e |
| M10 | P2 | una-pc | 40 | 48 | 4 | 122 | ms |  |  | e70db1e |
| M10 | P9 | una-pc | 100 | 3678.5 | 6 | 8624 | ms |  |  | e70db1e |
| M11 | P4 | una-pc | 10 | 6.16 | 6.06 | 6.28 | s |  |  | e70db1e |
| M12 | P4 | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M12 | P5 | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M13 | P4 | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M14 | sin-traidor-correcto | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M14 | traidor-correcto | una-pc | 20 | 100 | 100 | 100 | % | 100 | 20 de 20 | e70db1e |
| M14 | traidor-incorrecto | una-pc | 20 | 100 | 100 | 100 | % | 100 | 20 de 20 | e70db1e |
| M15 | sin-traidor-correcto | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | e70db1e |
| M15 | traidor-correcto | una-pc | 20 | 100 | 100 | 100 | % | 100 | 20 de 20 | e70db1e |
| M15 | traidor-incorrecto | una-pc | 20 | 100 | 100 | 100 | % | 100 | 20 de 20 | e70db1e |
| M16 | sin-traidor-correcto | una-pc | 10 | 36 | 36 | 36 | mensajes | 36 | 10 de 10 | e70db1e |
| M16 | traidor-correcto | una-pc | 20 | 36 | 36 | 36 | mensajes | 36 | 20 de 20 | e70db1e |
| M16 | traidor-incorrecto | una-pc | 20 | 36 | 36 | 36 | mensajes | 36 | 20 de 20 | e70db1e |
| M17 | sin-traidor-correcto | una-pc | 10 | 3 | 3 | 7 | ms |  |  | e70db1e |
| M17 | traidor-correcto | una-pc | 20 | 3 | 3 | 8 | ms |  |  | e70db1e |
| M17 | traidor-incorrecto | una-pc | 20 | 3 | 3 | 7 | ms |  |  | e70db1e |
| Resistencia | C3-gateway | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-inventario | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-inventario-db | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-monitor | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-pagos | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-pagos-db | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-pedidos-1 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-pedidos-2 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-pedidos-3 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-pedidos-4 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-pedidos-db | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-rabbitmq | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-redis | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-usuarios | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-usuarios-db | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-validacion-1 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-validacion-2 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-validacion-3 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| Resistencia | C3-validacion-4 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| resultado | C1 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | C2 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | C3 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| resultado | P1 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | e70db1e |
| resultado | P2 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | P3 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | P4 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | P5 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | P6 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | P7 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | P8 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | P9 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | P10 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
| resultado | S1 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | e70db1e |
