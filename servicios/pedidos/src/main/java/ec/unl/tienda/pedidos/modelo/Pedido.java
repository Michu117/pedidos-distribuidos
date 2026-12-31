package ec.unl.tienda.pedidos.modelo;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Un pedido con sus productos. El total y los precios son 0 hasta que se reserva el stock. */
public record Pedido(UUID id, String usuario, EstadoPedido estado, int nodoResponsable, BigDecimal total, String metodoPago,
                     UUID pagoId, String motivo, Instant creadoEn, Instant actualizadoEn, List<Item> items) {

    public record Item(long productoId, int cantidad, BigDecimal precioUnitario) {
    }
}
