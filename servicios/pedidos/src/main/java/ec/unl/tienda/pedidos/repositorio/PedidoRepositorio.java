package ec.unl.tienda.pedidos.repositorio;

import ec.unl.tienda.pedidos.modelo.EstadoPedido;
import ec.unl.tienda.pedidos.modelo.Pedido;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Acceso a las tablas de pedidos (seccion 8.4). Todas las operaciones usan el id del pedido como
 * clave de idempotencia y nodo_responsable para la recuperacion del coordinador.
 */
@Repository
public class PedidoRepositorio {

    private static final String BASE = """
        SELECT p.id, p.clave_idempotencia, p.estado, p.nodo_responsable, p.total,
               p.metodo_pago, p.pago_id, p.motivo, p.creado_en, p.actualizado_en
        FROM pedidos p
        """;

    private final JdbcTemplate jdbc;
    private final ItemPedidoRepositorio itemsRepo;
    private final RowMapper<Pedido> pedidosMapper;

    public PedidoRepositorio(JdbcTemplate jdbc, ItemPedidoRepositorio itemsRepo) {
        this.jdbc = jdbc;
        this.itemsRepo = itemsRepo;
        this.pedidosMapper = (rs, num) -> {
            UUID id = (UUID) rs.getObject("id");
            List<Pedido.ItemPedido> items = itemsRepo.itemsPara(id);
            return new Pedido(
                id,
                rs.getString("clave_idempotencia"),
                EstadoPedido.valueOf(rs.getString("estado")),
                rs.getInt("nodo_responsable"),
                rs.getBigDecimal("total"),
                rs.getString("metodo_pago"),
                (UUID) rs.getObject("pago_id"),
                rs.getString("motivo"),
                rs.getTimestamp("creado_en").toInstant(),
                rs.getTimestamp("actualizado_en").toInstant(),
                items
            );
        };
    }

    public Optional<Pedido> porClaveIdempotencia(String clave) {
        List<Pedido> resultado = jdbc.query(BASE + "WHERE p.clave_idempotencia = ?", pedidosMapper, clave);
        return resultado.isEmpty() ? Optional.empty() : Optional.of(resultado.get(0));
    }

    public Optional<Pedido> porId(UUID id) {
        List<Pedido> resultado = jdbc.query(BASE + "WHERE p.id = ?", pedidosMapper, id);
        return resultado.isEmpty() ? Optional.empty() : Optional.of(resultado.get(0));
    }

    public List<Pedido> todos() {
        return jdbc.query(BASE + "ORDER BY p.creado_en DESC", pedidosMapper);
    }

    public UUID guardar(String claveIdempotencia, int nodoResponsable, BigDecimal total,
                        String metodoPago, List<Pedido.ItemPedido> items) {
        UUID id = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO pedidos (id, clave_idempotencia, estado, nodo_responsable, total, metodo_pago, creado_en, actualizado_en) " +
            "VALUES (?, ?, 'RECIBIDO', ?, ?, ?, NOW(), NOW())",
            id, claveIdempotencia, nodoResponsable, total, metodoPago);
        for (Pedido.ItemPedido item : items) {
            jdbc.update(
                "INSERT INTO pedido_items (pedido_id, producto_id, cantidad, precio_unitario) VALUES (?, ?, ?, ?)",
                id, item.productoId(), item.cantidad(), item.precioUnitario());
        }
        return id;
    }

    public int actualizarEstado(UUID id, EstadoPedido estado, String metodoPago, UUID pagoId,
                                String motivo, BigDecimal total) {
        return jdbc.update(
            "UPDATE pedidos SET estado = ?, metodo_pago = COALESCE(?, metodo_pago), " +
            "pago_id = COALESCE(?, pago_id), motivo = COALESCE(?, motivo), " +
            "total = COALESCE(?, total), actualizado_en = NOW() WHERE id = ?",
            estado.name(), metodoPago, pagoId, motivo, total, id);
    }

    public int asignarNodoResponsable(UUID id, int nodoCaido, int nodoNuevo) {
        return jdbc.update(
            "UPDATE pedidos SET nodo_responsable = ? WHERE id = ? AND nodo_responsable = ?",
            nodoNuevo, id, nodoCaido);
    }

    public List<Pedido> pedidosDeNodo(int nodoId) {
        return jdbc.query(BASE + "WHERE p.nodo_responsable = ? ORDER BY p.creado_en", pedidosMapper, nodoId);
    }
}
