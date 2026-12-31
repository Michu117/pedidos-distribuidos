# Resumen de resultados

Lo genera `python3 pruebas/resumen.py` a partir de los CSV de esta carpeta. No se edita a mano.

| Métrica | Prueba | Escenario | Casos | Mediana | Mínimo | Máximo | Unidad | Esperado | Cumplen | Commit |
|---|---|---|---:|---:|---:|---:|---|---|---:|---|
| M1 | M1 | una-pc | 10 | 17 | 17 | 17 | contenedores | 17 | 10 de 10 | 2aed326 |
| M2 | C1-01-clientes | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M2 | C1-05-clientes | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M2 | C1-20-clientes | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M3 | C1-01-clientes | una-pc | 1000 | 54 | 30 | 1413 | ms |  |  | 2aed326 |
| M3 | C1-05-clientes | una-pc | 1000 | 99 | 40 | 711 | ms |  |  | 2aed326 |
| M3 | C1-20-clientes | una-pc | 1000 | 219 | 50 | 815 | ms |  |  | 2aed326 |
| M3 percentil 95 | C1-01-clientes | una-pc | 10 | 90.35 | 64.3 | 104.2 | ms |  |  | 2aed326 |
| M3 percentil 95 | C1-05-clientes | una-pc | 10 | 352.1 | 174.6 | 605.6 | ms |  |  | 2aed326 |
| M3 percentil 95 | C1-20-clientes | una-pc | 10 | 566.1 | 255.2 | 650.4 | ms |  |  | 2aed326 |
| M4 | P8 | una-pc | 10 | 0 | 0 | 0 | pedidos | 0 | 10 de 10 | 2aed326 |
| M5 | C2 | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M6 | P3 | una-pc | 10 | 0 | 0 | 0 | errores | 0 | 10 de 10 | 2aed326 |
| M6 | P9 | una-pc | 10 | 0 | 0 | 0 | errores | 0 | 10 de 10 | a1b598a-con-cambios |
| M7 | P1-ninguno | una-pc | 10 | 10.5 | 6 | 19 | unidades |  |  | 2aed326 |
| M7 | P1-ricart | una-pc | 10 | 0 | 0 | 0 | unidades | 0 | 10 de 10 | 2aed326 |
| M8 | P1-ricart | una-pc | 10 | 1 | 1 | 1 | nodos | 1 | 10 de 10 | 2aed326 |
| M9 | P2 | una-pc | 40 | 6 | 6 | 6 | mensajes | 6 | 40 de 40 | 2aed326 |
| M9 | P9 | una-pc | 100 | 8 | 6 | 18 | mensajes |  |  | a1b598a-con-cambios |
| M10 | P2 | una-pc | 40 | 30.5 | 3 | 82 | ms |  |  | 2aed326 |
| M10 | P9 | una-pc | 200 | 3353 | 4 | 11718 | ms |  |  | 2aed326, a1b598a-con-cambios |
| M11 | P4 | una-pc | 10 | 6.18 | 6.03 | 6.28 | s |  |  | 2aed326 |
| M12 | P4 | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M12 | P5 | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M13 | P4 | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M14 | sin-traidor-correcto | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M14 | traidor-correcto | una-pc | 20 | 100 | 100 | 100 | % | 100 | 20 de 20 | 2aed326 |
| M14 | traidor-incorrecto | una-pc | 20 | 100 | 100 | 100 | % | 100 | 20 de 20 | 2aed326 |
| M15 | sin-traidor-correcto | una-pc | 10 | 100 | 100 | 100 | % | 100 | 10 de 10 | 2aed326 |
| M15 | traidor-correcto | una-pc | 20 | 100 | 100 | 100 | % | 100 | 20 de 20 | 2aed326 |
| M15 | traidor-incorrecto | una-pc | 20 | 100 | 100 | 100 | % | 100 | 20 de 20 | 2aed326 |
| M16 | sin-traidor-correcto | una-pc | 10 | 36 | 36 | 36 | mensajes | 36 | 10 de 10 | 2aed326 |
| M16 | traidor-correcto | una-pc | 20 | 36 | 36 | 36 | mensajes | 36 | 20 de 20 | 2aed326 |
| M16 | traidor-incorrecto | una-pc | 20 | 36 | 36 | 36 | mensajes | 36 | 20 de 20 | 2aed326 |
| M17 | sin-traidor-correcto | una-pc | 10 | 3.5 | 3 | 8 | ms |  |  | 2aed326 |
| M17 | traidor-correcto | una-pc | 20 | 3 | 3 | 6 | ms |  |  | 2aed326 |
| M17 | traidor-incorrecto | una-pc | 20 | 3 | 3 | 4 | ms |  |  | 2aed326 |
| Resistencia | C3-gateway | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-inventario | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-inventario-db | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-monitor | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-pagos | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-pagos-db | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-pedidos-1 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-pedidos-2 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-pedidos-3 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-pedidos-4 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-pedidos-db | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-rabbitmq | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-redis | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-validacion-1 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-validacion-2 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-validacion-3 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| Resistencia | C3-validacion-4 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| resultado | C1 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | C2 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | C3 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | a1b598a-con-cambios |
| resultado | P1 | una-pc | 1 | 1 | 1 | 1 | paso | 1 | 1 de 1 | 2aed326 |
| resultado | P2 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | P3 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | P4 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | P5 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | P6 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | P7 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | P8 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
| resultado | P9 | una-pc | 20 | 1 | 1 | 1 | paso | 1 | 20 de 20 | 2aed326, a1b598a-con-cambios |
| resultado | P10 | una-pc | 10 | 1 | 1 | 1 | paso | 1 | 10 de 10 | 2aed326 |
