package ec.unl.tienda.usuarios;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Tabla usuarios. */
@Repository
public class UsuarioRepositorio {

    public record Cuenta(String nombre, String claveHash, String rol) {
    }

    private final JdbcClient base;

    public UsuarioRepositorio(JdbcClient base) {
        this.base = base;
    }

    /** Falso si el nombre ya esta en uso. */
    public boolean crear(Cuenta cuenta) {
        return base.sql("""
                INSERT INTO usuarios (nombre, clave_hash, rol) VALUES (:nombre, :hash, :rol)
                ON CONFLICT (nombre) DO NOTHING""")
                .param("nombre", cuenta.nombre()).param("hash", cuenta.claveHash()).param("rol", cuenta.rol())
                .update() == 1;
    }

    /** Crea la cuenta o, si ya existe, le pone esta clave y este rol. */
    public void fijar(Cuenta cuenta) {
        base.sql("""
                INSERT INTO usuarios (nombre, clave_hash, rol) VALUES (:nombre, :hash, :rol)
                ON CONFLICT (nombre) DO UPDATE SET clave_hash = EXCLUDED.clave_hash, rol = EXCLUDED.rol""")
                .param("nombre", cuenta.nombre()).param("hash", cuenta.claveHash()).param("rol", cuenta.rol())
                .update();
    }

    public Optional<Cuenta> buscar(String nombre) {
        return base.sql("SELECT nombre, clave_hash, rol FROM usuarios WHERE nombre = :nombre")
                .param("nombre", nombre)
                .query((fila, n) -> new Cuenta(fila.getString("nombre"), fila.getString("clave_hash"),
                        fila.getString("rol")))
                .optional();
    }
}
