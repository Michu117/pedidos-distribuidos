# Diagramas de comunicación

Los mensajes entre servicios viajan por RabbitMQ. El navegador solo habla con el gateway, por REST y WebSocket. Cada flecha lleva el nombre real del mensaje. Los mismos diagramas están como imagen en [`comunicacion/`](comunicacion).

## 1. Quién habla con quién

```mermaid
flowchart LR
    N[Navegador] -->|REST y WebSocket| G[Gateway Nginx]
    G -->|/api/pedidos, por turnos| P[Pedidos 1 a 4]
    G -->|/api/productos| I[Inventario]
    G -->|/api/usuarios| U[Usuarios]
    G -->|/api/monitor y /ws/monitor| M[Monitor]
    P <--> R((RabbitMQ))
    I <--> R
    C[Pagos] <--> R
    V[Validación 1 a 4] <--> R
    R -->|copia de todo| M
    M -->|órdenes de fallo| R
    P --- DP[(Base de Pedidos)]
    I --- DI[(Base de Inventario)]
    C --- DC[(Base de Pagos)]
    U --- DU[(Base de Usuarios)]
    P --- K[(Redis)]
    I --- K
```

Usuarios no usa la mensajería: cada servicio comprueba la sesión con la clave compartida (diagrama 9).

| Exchange | Qué lleva |
|---|---|
| `tienda.negocio` | Comandos y respuestas de la compra |
| `tienda.nodos` | Mensajes de Ricart-Agrawala, Bully y OM(1), y los latidos |
| `tienda.trazas` | Lo que ocurre dentro de cada proceso, para el panel y las mediciones |
| `tienda.control` | Fallos provocados desde el panel |

## 2. Una compra que se confirma

```mermaid
sequenceDiagram
    actor C as Cliente
    participant G as Gateway
    participant P as pedidos-2
    participant O as Otros 3 nodos
    participant I as Inventario
    participant C1 as Pagos
    participant V as Validadores
    C->>G: POST /api/pedidos (Idempotency-Key y cookie de sesión)
    G->>P: reenvía a un nodo
    P-->>C: 202, RECIBIDO
    P->>O: RA_REQUEST (3)
    O-->>P: RA_REPLY (3)
    Note over P: dentro de la sección crítica
    P->>I: INVENTARIO_CONSULTAR
    I-->>P: INVENTARIO_STOCK
    P->>I: INVENTARIO_RESERVAR
    I-->>P: INVENTARIO_RESERVADO
    Note over P: sale. STOCK_RESERVADO
    P->>C1: PAGO_AUTORIZAR
    C1-->>P: PAGO_AUTORIZADO
    Note over P: PAGO_AUTORIZADO
    P->>V: VALIDACION_SOLICITAR (4)
    V->>V: OM_VALOR (12) y OM_REENVIO (24)
    V-->>P: VALIDACION_DECIDIDA (4)
    Note over P: con 2 decisiones iguales, VALIDADO
    P->>I: INVENTARIO_CONFIRMAR
    I-->>P: INVENTARIO_CONFIRMADO
    Note over P: CONFIRMADO
```

## 3. Una compra que se devuelve

Ocurre, por ejemplo, con `tarjeta-descuadre`: se cobra 1,00 de menos y los validadores rechazan.

```mermaid
sequenceDiagram
    participant P as Pedidos
    participant O as Otros nodos
    participant I as Inventario
    participant C1 as Pagos
    participant V as Validadores
    V-->>P: VALIDACION_DECIDIDA (RECHAZAR)
    Note over P: COMPENSANDO
    P->>O: RA_REQUEST
    O-->>P: RA_REPLY
    P->>I: INVENTARIO_LIBERAR
    I-->>P: INVENTARIO_LIBERADO
    P->>C1: PAGO_REEMBOLSAR
    C1-->>P: PAGO_REEMBOLSADO
    Note over P: RECHAZADO
```

## 4. Estados del pedido

```mermaid
stateDiagram-v2
    [*] --> RECIBIDO
    RECIBIDO --> STOCK_RESERVADO
    STOCK_RESERVADO --> PAGO_AUTORIZADO
    PAGO_AUTORIZADO --> VALIDADO
    VALIDADO --> CONFIRMADO
    RECIBIDO --> COMPENSANDO: sin stock
    STOCK_RESERVADO --> COMPENSANDO: pago rechazado
    PAGO_AUTORIZADO --> COMPENSANDO: validación rechazada
    COMPENSANDO --> RECHAZADO
    CONFIRMADO --> [*]
    RECHAZADO --> [*]
```

## 5. Lamport

Antes de enviar, el proceso suma 1. Al recibir, toma `max(local, recibido) + 1`.

```mermaid
sequenceDiagram
    participant A as pedidos-1 (reloj 10)
    participant B as pedidos-2 (reloj 4)
    A->>B: RA_REQUEST, lamport 11
    Note over B: max(4, 11) + 1 = 12
    B-->>A: RA_REPLY, lamport 13
    Note over A: max(11, 13) + 1 = 14
```

## 6. Ricart-Agrawala: dos nodos quieren el mismo producto

Gana la marca menor. Si empatan, el número de nodo menor.

```mermaid
sequenceDiagram
    participant A as pedidos-1, marca 20
    participant B as pedidos-2, marca 23
    participant O as pedidos-3 y pedidos-4
    A->>B: RA_REQUEST (20)
    A->>O: RA_REQUEST (20)
    B->>A: RA_REQUEST (23)
    B->>O: RA_REQUEST (23)
    O-->>A: RA_REPLY
    O-->>B: RA_REPLY
    B-->>A: RA_REPLY, porque 20 es menor que 23
    Note over A: entra
    Note over A: hace esperar a pedidos-2
    Note over A: sale
    A-->>B: RA_REPLY
    Note over B: entra
```

## 7. Bully: cae el coordinador

```mermaid
sequenceDiagram
    participant P1 as pedidos-1
    participant P2 as pedidos-2
    participant P3 as pedidos-3
    participant P4 as pedidos-4, coordinador
    P4--xP3: deja de enviar LATIDO
    Note over P1,P3: 4 s sin latidos: caído
    P1->>P2: BULLY_ELECTION
    P1->>P3: BULLY_ELECTION
    P1->>P4: BULLY_ELECTION
    P2-->>P1: BULLY_OK
    P3-->>P1: BULLY_OK
    P2->>P3: BULLY_ELECTION
    P2->>P4: BULLY_ELECTION
    P3-->>P2: BULLY_OK
    P3->>P4: BULLY_ELECTION
    Note over P3: 2 s sin respuesta
    P3->>P1: BULLY_COORDINATOR
    P3->>P2: BULLY_COORDINATOR
    P3->>P4: BULLY_COORDINATOR
    Note over P3: retoma los pedidos de pedidos-4
```

## 8. OM(1): un general y sus tenientes

Se repite a la vez con cada validador como general, así que son 4 × (3 + 6) = 36 mensajes.

```mermaid
sequenceDiagram
    participant G as validacion-1, general
    participant A as validacion-2
    participant B as validacion-3
    participant T as validacion-4, traidor
    G->>A: OM_VALOR APROBAR
    G->>B: OM_VALOR APROBAR
    G->>T: OM_VALOR APROBAR
    A->>B: OM_REENVIO APROBAR
    A->>T: OM_REENVIO APROBAR
    B->>A: OM_REENVIO APROBAR
    B->>T: OM_REENVIO APROBAR
    T->>A: OM_REENVIO RECHAZAR
    T->>B: OM_REENVIO APROBAR
    Note over A: APROBAR, APROBAR, RECHAZAR: aprueba
    Note over B: APROBAR en los tres: aprueba
```

## 9. Inicio de sesión

```mermaid
sequenceDiagram
    actor C as Cliente
    participant G as Gateway
    participant U as Usuarios
    participant P as Pedidos
    C->>G: POST /api/usuarios/entrar (usuario y clave)
    G->>U: reenvía, si no hay demasiados intentos
    Note over U: compara la clave con BCrypt y firma la sesión
    U-->>C: 200, cookie de sesión de 2 horas
    C->>G: POST /api/pedidos con la cookie
    G->>P: reenvía a un nodo
    Note over P: comprueba la firma, sin preguntar a Usuarios
    alt sesión válida
        P-->>C: 202, RECIBIDO
    else sin sesión o vencida
        P-->>C: 401, SIN_SESION
    end
```
