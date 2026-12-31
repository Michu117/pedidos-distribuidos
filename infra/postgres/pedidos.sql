-- Tablas de Pedidos, que comparten los cuatro nodos. PostgreSQL ejecuta este archivo solo la primera
-- vez que arranca. Si lo cambias:
-- docker compose down -v && docker compose up -d --build   (borra los datos de las bases)

CREATE TABLE pedidos (
    id                 uuid PRIMARY KEY,
    -- Quien compro. Los usuarios viven en su propia base, por eso no hay clave foranea
    usuario            text NOT NULL,
    -- Respaldo de Redis: la misma compra nunca crea dos pedidos
    clave_idempotencia text NOT NULL UNIQUE,
    estado             text NOT NULL CHECK (estado IN ('RECIBIDO', 'STOCK_RESERVADO', 'PAGO_AUTORIZADO',
                                                       'VALIDADO', 'CONFIRMADO', 'COMPENSANDO', 'RECHAZADO')),
    nodo_responsable   integer NOT NULL,
    -- 0 hasta que se reserva el stock, porque el precio lo dice Inventario
    total              numeric(12, 2) NOT NULL DEFAULT 0,
    metodo_pago        text NOT NULL,
    pago_id            uuid,
    motivo             text,
    creado_en          timestamptz NOT NULL,
    actualizado_en     timestamptz NOT NULL
);
-- El coordinador busca cada 2 s los que quedaron a medias
CREATE INDEX pedidos_pendientes ON pedidos (nodo_responsable) WHERE estado NOT IN ('CONFIRMADO', 'RECHAZADO');
CREATE INDEX pedidos_recientes ON pedidos (creado_en DESC);
CREATE INDEX pedidos_por_usuario ON pedidos (usuario, creado_en DESC);

CREATE TABLE pedido_items (
    pedido_id       uuid NOT NULL REFERENCES pedidos (id),
    producto_id     bigint NOT NULL,
    cantidad        integer NOT NULL CHECK (cantidad > 0),
    precio_unitario numeric(12, 2) NOT NULL DEFAULT 0,
    PRIMARY KEY (pedido_id, producto_id)
);
