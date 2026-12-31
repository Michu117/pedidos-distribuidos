package ec.unl.tienda.pedidos.repositorio;

import ec.unl.tienda.pedidos.modelo.EstadoPedido;
import ec.unl.tienda.pedidos.modelo.Pedido;
import ec.unl.tienda.pedidos.modelo.Pedido.Item;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tablas pedidos y pedido_items. Todo cambio exige que el pedido siga a nombre de este nodo: si otro
 * lo retomo porque dio a este por caido, el cambio no se aplica y este nodo lo deja.
 */
@Repository
public class PedidoRepositorio {

    private static final int RECIENTES = 200;

    private final JdbcClient base;

    public PedidoRepositorio(JdbcClient base) {
        this.base = base;
    }

    /** Falso si ya habia un pedido con esa clave. */
    @Transactional
    public boolean crear(UUID id, String usuario, String clave, int nodo, String metodo, Map<Long, Integer> items) {
        int nuevos = base.sql("""
                INSERT INTO pedidos (id, usuario, clave_idempotencia, estado, nodo_responsable, metodo_pago, creado_en, actualizado_en)
                VALUES (:id, :usuario, :clave, 'RECIBIDO', :nodo, :metodo, :ahora, :ahora)
                ON CONFLICT (clave_idempotencia) DO NOTHING""")
                .param("id", id).param("usuario", usuario).param("clave", clave).param("nodo", nodo).param("metodo", metodo)
                .param("ahora", ahora()).update();
        if (nuevos == 0) {
            return false;
        }
        items.forEach((producto, cantidad) -> base
                .sql("INSERT INTO pedido_items (pedido_id, producto_id, cantidad) VALUES (:id, :producto, :cantidad)")
                .param("id", id).param("producto", producto).param("cantidad", cantidad).update());
        return true;
    }

    public Optional<Pedido> porId(UUID id) {
        return leer("WHERE id = :valor", id).stream().findFirst();
    }

    public Optional<Pedido> porClave(String clave) {
        return leer("WHERE clave_idempotencia = :valor", clave).stream().findFirst();
    }

    /** Los ultimos 200, del mas nuevo al mas viejo. */
    public List<Pedido> recientes() {
        return leer("ORDER BY creado_en DESC, id LIMIT " + RECIENTES, null);
    }

    /** Lo mismo, solo con los pedidos de un usuario. */
    public List<Pedido> recientesDe(String usuario) {
        return leer("WHERE usuario = :valor ORDER BY creado_en DESC, id LIMIT " + RECIENTES, usuario);
    }

    public List<UUID> pendientesDe(int nodo) {
        return base.sql("""
                SELECT id FROM pedidos WHERE nodo_responsable = :nodo AND estado NOT IN ('CONFIRMADO', 'RECHAZADO')
                ORDER BY creado_en""").param("nodo", nodo).query(UUID.class).list();
    }

    /** Toma un pedido de un nodo caido (seccion 7.3). Verdadero solo para quien cambio la fila. */
    public boolean tomar(UUID id, int caido, int yo) {
        return base.sql("""
                UPDATE pedidos SET nodo_responsable = :yo WHERE id = :id AND nodo_responsable = :caido
                AND estado NOT IN ('CONFIRMADO', 'RECHAZADO')""")
                .param("yo", yo).param("id", id).param("caido", caido).update() == 1;
    }

    /** Guarda los precios y el total junto con el estado STOCK_RESERVADO. */
    @Transactional
    public boolean stockReservado(UUID id, int yo, Map<Long, BigDecimal> precios, BigDecimal total) {
        boolean cambio = base.sql("""
                UPDATE pedidos SET estado = 'STOCK_RESERVADO', total = :total, actualizado_en = :ahora
                WHERE id = :id AND nodo_responsable = :yo AND estado = 'RECIBIDO'""")
                .param("total", total).param("ahora", ahora()).param("id", id).param("yo", yo).update() == 1;
        if (cambio) {
            precios.forEach((producto, precio) -> base.sql("""
                    UPDATE pedido_items SET precio_unitario = :precio
                    WHERE pedido_id = :id AND producto_id = :producto""")
                    .param("precio", precio).param("id", id).param("producto", producto).update());
        }
        return cambio;
    }

    /** pagoId y motivo se conservan si llegan en null. */
    public boolean cambiar(UUID id, int yo, EstadoPedido desde, EstadoPedido hasta, UUID pagoId, String motivo) {
        return base.sql("""
                UPDATE pedidos SET estado = :hasta, pago_id = COALESCE(CAST(:pago AS uuid), pago_id),
                       motivo = COALESCE(CAST(:motivo AS text), motivo), actualizado_en = :ahora
                WHERE id = :id AND nodo_responsable = :yo AND estado = :desde""")
                .param("hasta", hasta.name()).param("pago", pagoId).param("motivo", motivo).param("ahora", ahora())
                .param("id", id).param("yo", yo).param("desde", desde.name()).update() == 1;
    }

    private List<Pedido> leer(String filtro, Object valor) {
        List<Pedido> pedidos = base.sql("SELECT * FROM pedidos " + filtro).param("valor", valor)
                .query((fila, n) -> pedido(fila)).list();
        if (pedidos.isEmpty()) {
            return pedidos;
        }
        record Linea(UUID pedido, Item item) {
        }
        Map<UUID, List<Item>> items = base
                .sql("SELECT * FROM pedido_items WHERE pedido_id IN (:ids) ORDER BY producto_id")
                .param("ids", pedidos.stream().map(Pedido::id).toList())
                .query((fila, n) -> new Linea(fila.getObject("pedido_id", UUID.class), new Item(
                        fila.getLong("producto_id"), fila.getInt("cantidad"), fila.getBigDecimal("precio_unitario"))))
                .list().stream()
                .collect(Collectors.groupingBy(Linea::pedido, Collectors.mapping(Linea::item, Collectors.toList())));
        return pedidos.stream().map(p -> new Pedido(p.id(), p.usuario(), p.estado(), p.nodoResponsable(), p.total(), p.metodoPago(),
                p.pagoId(), p.motivo(), p.creadoEn(), p.actualizadoEn(), items.getOrDefault(p.id(), List.of()))).toList();
    }

    private static Pedido pedido(ResultSet fila) throws SQLException {
        return new Pedido(fila.getObject("id", UUID.class), fila.getString("usuario"),
                EstadoPedido.valueOf(fila.getString("estado")), fila.getInt("nodo_responsable"),
                fila.getBigDecimal("total"), fila.getString("metodo_pago"),
                fila.getObject("pago_id", UUID.class), fila.getString("motivo"),
                fila.getObject("creado_en", OffsetDateTime.class).toInstant(),
                fila.getObject("actualizado_en", OffsetDateTime.class).toInstant(), List.of());
    }

    private static OffsetDateTime ahora() {
        return Instant.now().atOffset(ZoneOffset.UTC);
    }
}
