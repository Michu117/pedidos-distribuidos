package ec.unl.tienda.inventario;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tablas productos y reservas (constitucion, seccion 8.2).
 *
 * <p>Leer el stock y escribirlo son dos comandos separados, y reservar escribe
 * {@code disponibleVisto - cantidad}. No es un descuido: si aqui se restara sobre el valor actual, la
 * base evitaria la sobreventa y no se veria el trabajo de Ricart-Agrawala.
 */
@Repository
public class InventarioRepositorio {

    private static final String CONSULTA = """
            SELECT p.id, p.nombre, p.precio, p.stock_inicial, p.disponible,
                   COALESCE(SUM(r.cantidad), 0) > p.stock_inicial AS sobreventa
            FROM productos p
            LEFT JOIN reservas r ON r.producto_id = p.id AND r.estado <> 'LIBERADA'
            """;

    private final JdbcClient base;

    public InventarioRepositorio(JdbcClient base) {
        this.base = base;
    }

    public List<Producto> todos() {
        return base.sql(CONSULTA + "GROUP BY p.id ORDER BY p.id").query(Producto.class).list();
    }

    public Optional<Producto> uno(long id) {
        return base.sql(CONSULTA + "WHERE p.id = :id GROUP BY p.id").param("id", id)
                .query(Producto.class).optional();
    }

    /** Unidades que este pedido ya tiene apartadas de un producto. */
    public int reservadoPor(String pedido, long producto) {
        return base.sql("""
                SELECT COALESCE(SUM(cantidad), 0) FROM reservas
                WHERE pedido_id = :pedido AND producto_id = :producto AND estado = 'ACTIVA'""")
                .param("pedido", pedido).param("producto", producto).query(Integer.class).single();
    }

    /** Si el pedido ya tenia la reserva, no toca el stock. Devuelve la cantidad reservada. */
    @Transactional
    public int reservar(String pedido, long producto, int cantidad, int disponibleVisto) {
        int nuevas = base.sql("""
                INSERT INTO reservas (pedido_id, producto_id, cantidad, estado)
                VALUES (:pedido, :producto, :cantidad, 'ACTIVA')
                ON CONFLICT (pedido_id, producto_id) DO NOTHING""")
                .param("pedido", pedido).param("producto", producto).param("cantidad", cantidad).update();
        if (nuevas == 1) {
            base.sql("UPDATE productos SET disponible = :queda WHERE id = :producto")
                    .param("queda", disponibleVisto - cantidad).param("producto", producto).update();
            return cantidad;
        }
        return base.sql("SELECT cantidad FROM reservas WHERE pedido_id = :pedido AND producto_id = :producto")
                .param("pedido", pedido).param("producto", producto).query(Integer.class).single();
    }

    /** Devuelve al stock lo que siga reservado. Repetirlo, o liberar algo sin reserva, no cambia nada. */
    @Transactional
    public void liberar(String pedido, long producto) {
        base.sql("""
                UPDATE reservas SET estado = 'LIBERADA'
                WHERE pedido_id = :pedido AND producto_id = :producto AND estado = 'ACTIVA'
                RETURNING cantidad""")
                .param("pedido", pedido).param("producto", producto).query(Integer.class).optional()
                .ifPresent(cantidad -> base.sql(
                        "UPDATE productos SET disponible = disponible + :cantidad WHERE id = :producto")
                        .param("cantidad", cantidad).param("producto", producto).update());
    }

    /** Las reservas del pedido quedan vendidas. El stock ya se habia descontado. */
    public void confirmar(String pedido) {
        base.sql("UPDATE reservas SET estado = 'CONFIRMADA' WHERE pedido_id = :pedido AND estado = 'ACTIVA'")
                .param("pedido", pedido).update();
    }

    /** Deja el producto como nuevo, para preparar una prueba. Falso si no existe. */
    @Transactional
    public boolean reiniciar(long producto, int stock) {
        base.sql("DELETE FROM reservas WHERE producto_id = :producto").param("producto", producto).update();
        return base.sql("UPDATE productos SET stock_inicial = :stock, disponible = :stock WHERE id = :producto")
                .param("stock", stock).param("producto", producto).update() == 1;
    }
}
