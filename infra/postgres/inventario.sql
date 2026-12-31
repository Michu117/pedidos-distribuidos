-- Tablas de Inventario y productos de ejemplo. PostgreSQL ejecuta este archivo solo la primera vez
-- que arranca. Si lo cambias:
-- docker compose down -v && docker compose up -d --build   (borra los datos de las bases)

CREATE TABLE productos (
    id            bigint PRIMARY KEY,
    nombre        text NOT NULL,
    precio        numeric(12, 2) NOT NULL CHECK (precio > 0),
    stock_inicial integer NOT NULL CHECK (stock_inicial >= 0),
    -- Sin CHECK a proposito: Inventario no corrige una sobreventa, la muestra
    disponible    integer NOT NULL
);

CREATE TABLE reservas (
    pedido_id   text NOT NULL,
    producto_id bigint NOT NULL REFERENCES productos (id),
    cantidad    integer NOT NULL CHECK (cantidad > 0),
    estado      text NOT NULL CHECK (estado IN ('ACTIVA', 'CONFIRMADA', 'LIBERADA')),
    PRIMARY KEY (pedido_id, producto_id)
);
CREATE INDEX reservas_producto ON reservas (producto_id);

INSERT INTO productos (id, nombre, precio, stock_inicial, disponible) VALUES
    (1, 'Teclado mecánico',           45.00, 20, 20),
    (2, 'Mouse inalámbrico',          18.90, 35, 35),
    (3, 'Cable HDMI 2 m',             12.50, 10, 10),
    (4, 'Audífonos',                  29.99, 15, 15),
    (5, 'Memoria USB 64 GB',           8.00, 50, 50),
    (6, 'Base para laptop',           22.75, 12, 12),
    (7, 'Cámara web (última unidad)', 39.90,  1,  1),
    (8, 'Hub USB-C',                  27.40,  8,  8);
