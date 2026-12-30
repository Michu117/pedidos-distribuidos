# pedidos-distribuidos

Tienda en línea con microservicios para el proyecto final de la Unidad 2 de Sistemas Distribuidos (UNL). Dentro de cada compra se usan cuatro algoritmos distribuidos:

| Algoritmo | Para qué | Carpeta |
|---|---|---|
| Lamport | Ordenar los mensajes de todos los servicios | `reloj/` |
| Ricart-Agrawala | Que un solo nodo a la vez cambie el stock de un producto | `exclusion/` |
| Bully | Elegir quién retoma los pedidos de un nodo caído | `eleccion/` |
| Generales bizantinos OM(1) | Aprobar o rechazar un pedido aunque un validador mienta | `servicios/validacion/` |

**Estado:** Validación (generales bizantinos) y Pagos ya son reales. Lo demás sigue con piezas simuladas: Inventario siempre tiene stock y Pedidos no guarda nada. El despliegue en 4 PCs está en [`deploy/README.md`](deploy/README.md) y las pruebas en [`pruebas/README.md`](pruebas/README.md). Una compra simulada recorre todos los servicios por RabbitMQ.

## Levantar todo en una PC

Hace falta Git y Docker con Docker Compose 2.20 o superior (`docker compose version`), unos 4 GB de memoria libre y los puertos 8080 y 15672 sin usar. En Windows, abre Docker Desktop y usa Git Bash.

```bash
git clone https://github.com/Michu117/pedidos-distribuidos.git
cd pedidos-distribuidos
cp .env.example .env
docker compose up -d --build
```

En `.env` cambia las claves antes de levantar. La primera vez tarda varios minutos, porque descarga las imágenes y compila.

Comprueba que quedó bien:

```bash
docker compose ps
```

Deben salir 17 contenedores, todos `healthy`. `rabbitmq-init` prepara las colas y termina, por eso no aparece.

| Página | Dirección |
|---|---|
| Tienda, pedidos y panel | http://localhost:8080 |
| RabbitMQ | http://localhost:15672 (con `RABBIT_USER` y `RABBIT_PASS` de tu `.env`) |

## Hacer una compra simulada

La página usa datos de ejemplo y no habla con los servicios. Para que la compra recorra los servicios de verdad:

```bash
curl -X POST http://localhost:8080/api/pedidos \
  -H "Content-Type: application/json" -H "Idempotency-Key: prueba-1" \
  -d '{"items":[{"productoId":7,"cantidad":2}],"metodo":"tarjeta-ok"}'
```

Responde `{"pedidoId":"...","estado":"RECIBIDO"}`. Los mensajes de la compra quedan en la cola `monitor.copia`: en RabbitMQ entra a **Queues and Streams**, abre `monitor.copia`, pon 50 en **Messages** y pulsa **Get Message(s)**.

## Comandos útiles

```bash
docker compose logs -f pedidos-1                  # registro de un proceso
docker kill pedidos-4 && docker start pedidos-4   # simular una caída y volver
docker compose up -d --build pagos                # reconstruir un servicio
docker compose down                               # apagar
docker compose down -v                            # apagar y borrar los datos
```

Los archivos de `infra/postgres/` se ejecutan solo cuando la base está vacía. Si cambias uno, usa `docker compose down -v` y vuelve a levantar.

## Programar

Para compilar y probar fuera de Docker hacen falta Java 21 y Maven 3.9. Para el frontend, Node 22.

```bash
mvn verify                       # compila y prueba todo
mvn -pl exclusion -am test       # un módulo y lo que necesita

cd frontend
npm install
npm run ejemplo                  # pantallas con datos de ejemplo, sin servicios
npm run dev                      # pantallas con los servicios de Docker
```

Las pruebas de `BusRabbitTest` usan un RabbitMQ en Docker. Si Docker está apagado, se omiten.

### Empezar tu rama

```bash
git fetch --tags
git switch -c <tu-rama> base
```

Las ramas son `sebas-dev`, `tayron-dev`, `isaac-dev` y `fabricio-dev`. Se unen en `unificacion` y de ahí pasan a `main` con un pull request.

### Cambiar una pieza simulada por la real

| Pieza | Qué hacer |
|---|---|
| Reloj | Publicar la clase real en `RelojAutoConfiguration` |
| Exclusión mutua | Publicarla en `ExclusionAutoConfiguration` y poner `MUTEX_MODE=ricart` en `.env` |
| Detector y elección | Publicarlas en `EleccionAutoConfiguration` |
| Pedidos, Inventario, Pagos y Validación | Borrar `SimuladoConfig` de su servicio (y `CompraSimuladaController` en Pedidos) |

Al arrancar, cada proceso escribe qué piezas simuladas usa: `docker compose logs | grep "Piezas simuladas"`.

Los algoritmos se prueban sin RabbitMQ con `BusEnMemoria`, que conecta varios nodos en una misma prueba y permite perder mensajes, retrasarlos y apagar un nodo. Hay ejemplos en `comun/src/test/`.

### Datos de ejemplo

`pruebas/ejemplo.csv` y `frontend/src/comun/datos-ejemplo.json` son inventados. Sirven para escribir los scripts y las pantallas, no son mediciones. Traen dos compras del mismo producto (una con un validador traidor y otra que se rechaza y se devuelve) y una elección por la caída de `pedidos-4`.

Para que la página use los servicios reales, pon `VITE_DATOS_EJEMPLO=false` en `.env` y ejecuta `docker compose up -d --build gateway`. En la base todavía no hay catálogo ni lista de pedidos, así que esas pantallas mostrarán un error.

## Carpetas

```
comun/         mensajes, bus, interfaces y piezas simuladas
reloj/  exclusion/  eleccion/     un algoritmo en cada una
servicios/     pedidos, inventario, pagos, validacion y monitor
frontend/      React: tienda, pedidos y panel
gateway/       Nginx: sirve la página y reparte /api y /ws
infra/         colas de RabbitMQ y tablas de PostgreSQL
pruebas/       datos de ejemplo y scripts de medición
```
