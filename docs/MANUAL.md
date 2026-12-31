# Manual técnico

Cómo instalar, usar, probar y mantener la tienda distribuida. Los recorridos de los mensajes están en [`COMUNICACION.md`](COMUNICACION.md).

## 1. Requisitos

| | Una PC | Cada PC, en el modo de cuatro |
|---|---|---|
| Programas | Git y Docker con Compose 2.20 o superior | Lo mismo, y Tailscale si se trabaja a distancia |
| Memoria libre | Unos 4 GB | Menos: cada PC levanta solo su parte |
| Puertos | 8080 y 15672 | Los de la tabla de [`deploy/README.md`](../deploy/README.md) |

En Windows se usa Docker Desktop y Git Bash. Python 3.9 o superior hace falta solo para las pruebas.

## 2. Instalar

- **Una PC:** sigue el [`README.md`](../README.md). Son tres pasos: clonar, copiar `.env.example` a `.env` y ejecutar `docker compose up -d --build`.
- **Cuatro PCs:** sigue [`deploy/README.md`](../deploy/README.md), con Tailscale o con un router.

## 3. Procesos

| Proceso | Copias | Qué hace | Guarda datos en |
|---|---|---|---|
| `pedidos-1` a `pedidos-4` | 4 | Reciben la compra y la llevan hasta el final. Ejecutan Ricart-Agrawala y Bully | PostgreSQL (compartida por los cuatro) y Redis |
| `validacion-1` a `validacion-4` | 4 | Acuerdan aprobar o rechazar con OM(1) | No guardan |
| `inventario` | 1 | Productos, stock y reservas | PostgreSQL y Redis |
| `pagos` | 1 | Cobro y reembolso de prueba | PostgreSQL |
| `usuarios` | 1 | Registro e inicio de sesión. No participa en la compra | PostgreSQL |
| `monitor` | 1 | Copia de los mensajes, panel y fallos provocados | Memoria: los últimos 50 000 mensajes |
| `gateway` | 1 | Entrada única. Sirve la página y reparte las peticiones | No guarda |

Además están RabbitMQ, Redis y las cuatro bases PostgreSQL. En total son 19 contenedores.

## 4. Usar el sistema

| Página | Quién entra | Para qué |
|---|---|---|
| `/entrar` | Todos | Iniciar sesión o crear una cuenta de cliente |
| `/tienda` | Todos. Comprar pide sesión | Comprar. El método de pago de prueba permite provocar un rechazo |
| `/pedidos` | Con sesión | Un cliente ve los suyos; un administrador, todos. Ver cada pedido, su estado, el nodo que lo atiende y el motivo si se rechazó |
| `/panel` | Administrador | Ver el coordinador, los permisos, los votos y los mensajes. También provocar pérdida, retraso o un validador traidor |

| Método de pago | Resultado |
|---|---|
| `tarjeta-ok` | Se confirma |
| `tarjeta-rechazada` | Se rechaza y se devuelve el stock |
| `tarjeta-descuadre` | Cobra 1,00 de menos: los validadores rechazan y se devuelven el stock y el dinero |

### API

Todas las rutas pasan por el gateway, en el puerto 8080.

| Ruta | Quién | Qué hace |
|---|---|---|
| `POST /api/usuarios/registro` | Todos | Crea un cliente y abre su sesión. Cuerpo: `usuario` y `clave`. Responde 201 |
| `POST /api/usuarios/entrar` | Todos | Abre la sesión. Responde `usuario` y `rol` |
| `POST /api/usuarios/salir` | Todos | Borra la cookie de la sesión |
| `POST /api/pedidos` | Con sesión | Crea un pedido. Exige el encabezado `Idempotency-Key`. Responde 202 |
| `GET /api/pedidos` | Con sesión | Los últimos 200: los propios, o todos si es administrador |
| `GET /api/pedidos/{id}` | Con sesión | Uno. El de otro cliente responde 404 |
| `GET /api/productos` | Todos | Catálogo, con stock y aviso de sobreventa |
| `POST /api/productos/{id}/reiniciar` | Administrador | Deja el stock indicado y borra sus reservas. Solo para preparar pruebas |
| `GET /api/monitor/nodos` | Administrador | Estado, coordinador y reloj de cada proceso |
| `POST /api/monitor/fallas` | Administrador | Provoca un fallo |
| `GET /api/monitor/exportar` | Administrador | Mensajes en CSV. Acepta `desde`, `hasta` y `correlacion` |
| `/ws/monitor` | Administrador | Mensajes en vivo |

Los errores tienen la forma `{"error": "CODIGO", "mensaje": "texto"}`. Sin sesión se responde 401 y sin permiso, 403.

### Sesiones

- Al entrar, `usuarios` firma un token (JWT con HMAC-SHA256) que dura 2 horas y viaja en una cookie que la página no puede leer (`HttpOnly`, `SameSite=Strict`).
- Cada servicio comprueba la firma por su cuenta con `SESION_CLAVE`. Por eso, si `usuarios` cae, quien ya entró sigue comprando.
- Cada servicio declara en su `application.yml` qué rutas son libres y cuáles piden sesión. Cualquier otra es solo para administradores.
- Las claves se guardan con BCrypt. El gateway limita los intentos de entrar y registrarse a 30 por minuto y dirección, con margen para 15 seguidos.
- Por la página solo se crean clientes. La cuenta de administrador sale de `ADMIN_USUARIO` y `ADMIN_CLAVE` cada vez que arranca `usuarios`.

Límites conocidos: salir borra la cookie, pero el token vale hasta que vence. Para anular todas las sesiones se cambia `SESION_CLAVE` y se reinician los servicios. La conexión es HTTP, así que la clave viaja sin cifrar en la red local; con Tailscale la cifra la propia red.

## 5. Configuración

Todo llega por variables de entorno. En una PC se cambian en `.env`; en cuatro, en `.env.distribuido`.

| Variable | Para qué |
|---|---|
| `MUTEX_MODE` | `ricart` es lo normal. `ninguno` quita la exclusión mutua, para mostrar la sobreventa |
| `VITE_DATOS_EJEMPLO` | `true` muestra la página con datos inventados, sin servicios |
| `SESION_CLAVE` | Firma las sesiones. Al menos 32 caracteres e igual en todos los servicios |
| `ADMIN_USUARIO`, `ADMIN_CLAVE` | Cuenta de administrador. La clave lleva al menos 8 caracteres |
| `RABBIT_*`, `REDIS_PASS`, `*_DB_*`, `INTERNAL_TOKEN` | Usuarios y claves. Se cambian antes de levantar |

Los tiempos de los algoritmos tienen valores por defecto y se pueden cambiar en el `environment` de cada servicio:

| Variable | Valor | Qué controla |
|---|---|---|
| `LATIDO_MS` | 1000 | Cada cuánto avisa un nodo que sigue vivo |
| `CAIDA_MS` | 4000 | Silencio necesario para darlo por caído |
| `INGRESO_MS` | 4000 | Espera de un nodo recién arrancado antes de participar |
| `REENVIO_REQUEST_MS` | 1000 | Cada cuánto se repite un permiso sin responder |
| `ESPERA_OK_MS` | 2000 | Espera de `BULLY_OK` |
| `ESPERA_COORDINATOR_MS` | 4000 | Espera del anuncio del nuevo coordinador |

## 6. Qué pasa cuando algo cae

Comprobado con `pruebas/c3_caida_servicios.py`, que apaga cada contenedor con compras en curso.

| Cae | Efecto | Al volver |
|---|---|---|
| Un nodo de Pedidos | Se sigue vendiendo. El coordinador termina sus pedidos | Retoma los suyos. `pedidos-4` vuelve a coordinar |
| Un validador | Se sigue vendiendo | Participa en el siguiente pedido |
| Monitor | Se sigue vendiendo, sin panel | El panel se reconecta |
| Usuarios o su base | Se sigue vendiendo a quien ya entró. Nadie nuevo puede entrar ni registrarse | Se puede entrar otra vez |
| Redis | Se sigue vendiendo. La base evita los pedidos repetidos | Vuelve a guardar el catálogo |
| Inventario, Pagos o sus bases | Se aceptan compras, pero quedan esperando | Terminan. Si tardó más de unos 15 s, algunas se rechazan con todo devuelto |
| RabbitMQ | Se aceptan compras, pero no avanzan | Los servicios se reconectan solos y las compras terminan. Alguna puede rechazarse, con todo devuelto |
| Gateway o la base de Pedidos | No se puede comprar | Lo que estaba en curso termina |

En cuatro PCs, solo pc4 se puede desconectar sin detener la venta.

## 7. Pruebas

```bash
mvn verify                        # pruebas de código. Con Docker activo no se omite ninguna
python3 pruebas/todas.py          # las diez pruebas del sistema, la carga, la caída de Inventario y las sesiones
python3 pruebas/resumen.py        # junta los resultados en pruebas/resultados/RESUMEN.md
```

El detalle de cada prueba está en [`pruebas/README.md`](../pruebas/README.md).

## 8. Problemas frecuentes

| Síntoma | Causa y solución |
|---|---|
| `Falta RABBIT_USER en .env` | No existe `.env`: cópialo de `.env.example` |
| Un servicio queda `unhealthy` | No llega a RabbitMQ o a su base. Mira `docker compose logs <servicio>` |
| `password authentication failed` en una base | Se cambió la clave después de crearla. `docker compose down -v` la recrea y **borra sus datos** |
| Falta una tabla o una columna | La base se creó con una versión anterior de `infra/postgres/`. Misma solución |
| `Falta SESION_CLAVE en .env` | Tu `.env` es anterior al inicio de sesión. Copia de `.env.example` las variables que faltan |
| No se puede entrar al panel | Solo entra la cuenta de `ADMIN_USUARIO`. Si cambiaste su clave en `.env`, ejecuta `docker compose up -d usuarios` |
| El puerto 8080 está ocupado | Otro programa lo usa. Ciérralo o apaga el otro modo con `docker compose down` |
| `esta PC no tiene la IP ...` | `.env.pc` o la lista de IP no coinciden con esta PC, o Tailscale está apagado |
| `revisar_red.sh` marca FALLA en un puerto | El firewall de esa PC lo bloquea o esa parte no está levantada. El script indica cuál |
| Los pedidos se rechazan con «Sin stock suficiente» | Se agotó. Reinicia el producto con `POST /api/productos/{id}/reiniciar` |

## 9. Mantenimiento

- **Actualizar un servicio:** `docker compose up -d --build <servicio>`.
- **Ver mensajes fallidos:** en RabbitMQ, las colas que terminan en `.dlq` guardan los que fallaron tres veces.
- **Agregar un nodo de Pedidos:** requiere su contenedor, su cola en `infra/rabbitmq/definitions.json`, su número en `NODOS_PEDIDOS` y su dirección en el gateway.
- **Límite conocido:** si un nodo se congela más de 4 segundos dentro de la sección crítica y luego sigue, podría haber dos nodos dentro a la vez. El sistema supone que un nodo caído se detiene del todo.
