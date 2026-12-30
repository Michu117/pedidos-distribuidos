package ec.unl.tienda.pagos;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PagoRepositorio {

    private final JdbcClient base;

    public PagoRepositorio(JdbcClient base) {
        this.base = base;
    }

    /** Guarda el pago y devuelve el que quedo: si el pedido ya tenia uno, es el anterior. */
    public Pago guardarSiFalta(Pago pago) {
        base.sql("""
                INSERT INTO pagos (id, pedido_id, monto, estado) VALUES (:id, :pedido, :monto, :estado)
                ON CONFLICT (pedido_id) DO NOTHING""")
                .param("id", pago.id()).param("pedido", pago.pedidoId())
                .param("monto", pago.monto()).param("estado", pago.estado().name())
                .update();
        return delPedido(pago.pedidoId()).orElseThrow();
    }

    public Optional<Pago> delPedido(String pedidoId) {
        return base.sql("SELECT id, pedido_id, monto, estado FROM pagos WHERE pedido_id = :pedido")
                .param("pedido", pedidoId).query(Pago.class).optional();
    }

    /** No cambia nada si ya estaba reembolsado. */
    public void reembolsar(UUID id) {
        base.sql("UPDATE pagos SET estado = 'REEMBOLSADO' WHERE id = :id AND estado = 'AUTORIZADO'")
                .param("id", id).update();
    }
}
