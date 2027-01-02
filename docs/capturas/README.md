# Capturas

## Figuras del informe

Tomadas el 1 de enero de 2027 con el sistema repartido en las cuatro PCs, unidas por Tailscale.

| Captura | Figura | Qué muestra |
|---|---|---|
| `tailscale-fig-2-compra-por-lamport.png` | 2 | Primeros mensajes de una compra, ordenados por las marcas de Lamport |
| `tailscale-fig-3-tienda-sin-y-con-ricart.png` | 3 | Veinte compras de la última unidad: a la izquierda sin exclusión mutua, a la derecha con Ricart-Agrawala |
| `tailscale-fig-4-caida-de-pedidos-4.png` | 4 | Antes y después de apagar `pedidos-4`. El pedido `40cf6fce` quedó a medias en ese nodo y lo terminó `pedidos-3` |
| `tailscale-fig-5-validador-traidor.png` | 5 | Votos con `validacion-4` como traidor |
| `tailscale-fig-6-revisar-red.png` | 6 | Texto de `deploy/revisar_red.sh tailscale`, 21 de 21, dibujado como terminal |

## Las mismas pantallas en una sola PC

Tomadas el 31 de diciembre de 2026 con el sistema completo en una sola PC.

| Captura | Equivale a la figura | Qué muestra |
|---|---|---|
| `fig-2-compra-por-lamport.png` | 2 | Mensajes de una compra, ordenados por las marcas de Lamport |
| `fig-3-tienda-sin-y-con-ricart.png` | 3 | Veinte compras de la última unidad: a la izquierda sin exclusión mutua, a la derecha con Ricart-Agrawala |
| `fig-4-caida-de-pedidos-4.png` | 4 | Antes y después de apagar `pedidos-4`. Los pedidos `efae260b` y `4c63f681` estaban a medias en ese nodo y los terminó `pedidos-3` |
| `fig-5-validador-traidor.png` | 5 | Votos con `validacion-4` como traidor |

## Inicio de sesión

Tomadas el 31 de diciembre de 2026 con el sistema en marcha y una cuenta de prueba.

| Captura | Qué muestra |
|---|---|
| `acceso-crear-cuenta.png` | Página para crear una cuenta |
| `mis-pedidos-cliente.png` | Un cliente ve solo sus pedidos |

## Capturas de E4 (Validación, Pagos, despliegue y pruebas)

Tomadas el 30 de diciembre de 2026 en la rama `fabricio-dev`, antes de unir las ramas. No son mediciones: los números del informe salen de `pruebas/resultados/`.

| Captura | Qué muestra |
|---|---|
| `codigo-validador.png`, `codigo-voto.png`, `codigo-traidor.png` | Rondas, voto y traidor de Validación |
| `codigo-generales-bizantinos.png` | Acuerdo por general y decisión final de OM(1) |
| `codigo-pruebas-om1.png` | Prueba que recorre todas las mentiras posibles de un traidor |
| `codigo-pagos.png`, `codigo-despliegue.png` | Servicio de Pagos y despliegue en 4 PCs |
| `panel-validacion-traidor-real.png` | Validación real en Docker, con `validacion-4` como traidor. Los mensajes se leyeron de RabbitMQ y se pasaron a la pantalla, porque el Monitor todavía no está |
| `panel-*-datos-de-ejemplo.png` | Las pantallas con `datos-ejemplo.json`. **No es una ejecución real** |
| `terminal-pagos-tabla.png` | Tabla real de Pagos tras compras con los tres métodos: 20.00, rechazada y 1,00 de menos |
| `terminal-pruebas-java.png` | Pruebas de Validación y Pagos, todas activas |
| `terminal-pruebas-scripts.png` | Pruebas de los scripts, con un gateway falso |
| `terminal-m1-contenedores.png` | 17 contenedores sanos en una PC, antes de agregar Usuarios y su base |
| `terminal-revisar-red-una-maquina.png` | Las cuatro partes del despliegue **en una sola máquina**, con una IP para cada una. Falta repetirla en 4 PCs |
