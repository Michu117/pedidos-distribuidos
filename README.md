# pedidos-distribuidos

Tienda en línea con microservicios para el proyecto final de la Unidad 2 de Sistemas Distribuidos (UNL). Dentro de cada compra se usan cuatro algoritmos distribuidos:

| Algoritmo | Para qué | Carpeta |
|---|---|---|
| Lamport | Ordenar los mensajes de todos los servicios | `reloj/` |
| Ricart-Agrawala | Que un solo nodo a la vez cambie el stock de un producto | `exclusion/` |
| Bully | Elegir quién retoma los pedidos de un nodo caído | `eleccion/` |
| Generales bizantinos OM(1) | Aprobar o rechazar un pedido aunque un validador mienta | `servicios/validacion/` |

Todos los servicios y algoritmos son reales. El despliegue en 4 PCs está en [`deploy/README.md`](deploy/README.md) y las pruebas en [`pruebas/README.md`](pruebas/README.md). También hay un [manual técnico](docs/MANUAL.md) y [diagramas de comunicación](docs/COMUNICACION.md).

## Levantar todo en una PC

Hace falta Git y Docker con Docker Compose 2.20 o superior (`docker compose version`), unos 4 GB de memoria libre y los puertos 8080 y 15672 sin usar. En Windows, abre Docker Desktop y usa Git Bash.

```bash
git clone https://github.com/Michu117/pedidos-distribuidos.git
cd pedidos-distribuidos
cp .env.example .env
docker compose up -d --build
```

En `.env` cambia las claves antes de levantar. `ADMIN_USUARIO` y `ADMIN_CLAVE` son la cuenta con la que se entra al panel; `SESION_CLAVE` necesita al menos 32 caracteres. La primera vez tarda varios minutos, porque descarga las imágenes y compila.

Comprueba que quedó bien:

```bash
docker compose ps
```

Deben salir 19 contenedores, todos `healthy`. `rabbitmq-init` prepara las colas y termina, por eso no aparece.

| Página | Dirección |
|---|---|
| Tienda, pedidos y panel | http://localhost:8080 |
| RabbitMQ | http://localhost:15672 (con `RABBIT_USER` y `RABBIT_PASS` de tu `.env`) |

## Probarlo

1. En **Entrar**, usa la cuenta de administrador de tu `.env`. Un cliente crea la suya en la misma página y solo ve la tienda y sus pedidos.
2. En **Tienda**, compra un producto. Debe terminar en «confirmado» con su precio.
3. En **Panel** se ven el coordinador, los permisos por producto, los votos de los validadores y los mensajes ordenados por Lamport.
4. Ejecuta `docker kill pedidos-4`: a los 6 segundos coordina `pedidos-3` y la tienda sigue vendiendo. Con `docker start pedidos-4` vuelve a coordinar.
5. Cambia el método de pago a «cobra 1,00 de menos»: los validadores rechazan el pedido y se devuelven el dinero y el stock.

También se puede comprar sin la página. La primera orden crea una cuenta y guarda la sesión en `cookies.txt`:

```bash
curl -c cookies.txt http://localhost:8080/api/usuarios/registro \
  -H "Content-Type: application/json" -d '{"usuario":"ana","clave":"una-clave-larga"}'
curl -b cookies.txt -X POST http://localhost:8080/api/pedidos \
  -H "Content-Type: application/json" -H "Idempotency-Key: prueba-1" \
  -d '{"items":[{"productoId":2,"cantidad":1}],"metodo":"tarjeta-ok"}'
```

Para mostrar la sobreventa, levanta Pedidos sin exclusión mutua con `MUTEX_MODE=ninguno docker compose up -d` y vuelve con `docker compose up -d`. `python3 pruebas/p01_sobreventa.py` lo hace solo.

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

Al arrancar, cada proceso escribe qué piezas simuladas usa: `docker compose logs | grep "Piezas simuladas"`. La lista debe salir vacía, salvo en el monitor, que no tiene reloj propio.

Los algoritmos se prueban sin RabbitMQ con `BusEnMemoria`, que conecta varios nodos en una misma prueba y permite perder mensajes, retrasarlos y apagar un nodo. Las pruebas de Pedidos, Inventario, Pagos, Usuarios y `BusRabbitTest` levantan sus bases en Docker; si está apagado, se omiten.

### Datos de ejemplo

`pruebas/ejemplo.csv` y `frontend/src/comun/datos-ejemplo.json` son inventados. Sirven para escribir los scripts y las pantallas, no son mediciones. Traen dos compras del mismo producto (una con un validador traidor y otra que se rechaza y se devuelve) y una elección por la caída de `pedidos-4`.

Para ver la página con esos datos, sin servicios, usa `npm run ejemplo`.

## Carpetas

```
comun/         mensajes, bus, interfaces y piezas simuladas para las pruebas
reloj/  exclusion/  eleccion/     un algoritmo en cada una
servicios/     pedidos, inventario, pagos, validacion, monitor y usuarios
frontend/      React: acceso, tienda, pedidos y panel
gateway/       Nginx: sirve la página y reparte /api y /ws
infra/         colas de RabbitMQ y tablas de PostgreSQL
pruebas/       datos de ejemplo y scripts de medición
```
