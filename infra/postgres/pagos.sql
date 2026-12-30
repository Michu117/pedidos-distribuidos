-- Tabla de Pagos. PostgreSQL ejecuta este archivo solo la primera vez que arranca. Si lo cambias:
-- docker compose down -v && docker compose up -d --build   (borra los datos de las bases)

CREATE TABLE pagos (
    id        uuid PRIMARY KEY,
    -- Un pago por pedido: un PAGO_AUTORIZAR repetido no cobra dos veces
    pedido_id text NOT NULL UNIQUE,
    -- Lo que se cobro. En un pago rechazado es 0
    monto     numeric(12, 2) NOT NULL CHECK (monto >= 0),
    estado    text NOT NULL CHECK (estado IN ('AUTORIZADO', 'RECHAZADO', 'REEMBOLSADO'))
);
