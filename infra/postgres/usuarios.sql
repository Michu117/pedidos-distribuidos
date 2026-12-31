-- Tabla de Usuarios. PostgreSQL ejecuta este archivo solo la primera vez que arranca. Si lo cambias:
-- docker compose down -v && docker compose up -d --build   (borra los datos de las bases)

CREATE TABLE usuarios (
    -- En minusculas. No cambia: los pedidos lo guardan
    nombre     text PRIMARY KEY,
    -- BCrypt. La contrasena nunca se guarda
    clave_hash text NOT NULL,
    rol        text NOT NULL CHECK (rol IN ('cliente', 'admin')),
    creado_en  timestamptz NOT NULL DEFAULT now()
);
