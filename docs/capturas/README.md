# Capturas de E4 (Validación, Pagos, despliegue y pruebas)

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
| `terminal-m1-contenedores.png` | 17 contenedores sanos en una PC |
| `terminal-revisar-red-una-maquina.png` | Las cuatro partes del despliegue **en una sola máquina**, con una IP para cada una. Falta repetirla en 4 PCs |
