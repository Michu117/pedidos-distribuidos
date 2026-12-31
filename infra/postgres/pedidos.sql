-- E3: tablas pedidos, pedido_items y pagos (seccion 8.4 de la constitucion).
-- PostgreSQL ejecuta este archivo solo la primera vez que arranca.
-- Si lo cambias: docker compose down -v && docker compose up -d --build   (borra los datos de las bases)

CREATE TABLE IF NOT EXISTS pedidos (
    id UUID PRIMARY KEY,
    clave_idempotencia VARCHAR(255) UNIQUE NOT NULL,
    estado VARCHAR(40) NOT NULL DEFAULT 'RECIBIDO',
    nodo_responsable INTEGER NOT NULL,
    total NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    metodo_pago VARCHAR(40),
    pago_id UUID,
    motivo VARCHAR(255),
    creado_en TIMESTAMP NOT NULL DEFAULT NOW(),
    actualizado_en TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS pedido_items (
    pedido_id UUID NOT NULL REFERENCES pedidos(id) ON DELETE CASCADE,
    producto_id BIGINT NOT NULL,
    cantidad INTEGER NOT NULL,
    precio_unitario NUMERIC(12,2) NOT NULL,
    PRIMARY KEY (pedido_id, producto_id)
);

CREATE TABLE IF NOT EXISTS pagos (
    id UUID PRIMARY KEY,
    pedido_id UUID UNIQUE NOT NULL REFERENCES pedidos(id) ON DELETE CASCADE,
    monto NUMERIC(12,2) NOT NULL,
    estado VARCHAR(40) NOT NULL DEFAULT 'PENDIENTE'
);
