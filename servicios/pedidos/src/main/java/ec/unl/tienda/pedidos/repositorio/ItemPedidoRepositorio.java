package ec.unl.tienda.pedidos.repositorio;

import ec.unl.tienda.pedidos.modelo.Pedido;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Acceso a los items de un pedido (tabla pedido_items).
 */
@Repository
public class ItemPedidoRepositorio {

    private static final RowMapper<Pedido.ItemPedido> MAPER = (rs, num) -> new Pedido.ItemPedido(
        rs.getLong("producto_id"),
        rs.getInt("cantidad"),
        rs.getBigDecimal("precio_unitario")
    );

    private final JdbcTemplate jdbc;

    public ItemPedidoRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Pedido.ItemPedido> itemsPara(UUID pedidoId) {
        return jdbc.query(
            "SELECT producto_id, cantidad, precio_unitario FROM pedido_items WHERE pedido_id = ? ORDER BY producto_id",
            MAPER, pedidoId);
    }
}
