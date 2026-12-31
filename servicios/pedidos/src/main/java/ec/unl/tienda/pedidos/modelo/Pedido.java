package ec.unl.tienda.pedidos.modelo;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Representa un pedido y sus items (seccion 8.4 de la constitucion).
 */
public record Pedido(
    UUID id,
    String claveIdempotencia,
    EstadoPedido estado,
    int nodoResponsable,
    BigDecimal total,
    String metodoPago,
    UUID pagoId,
    String motivo,
    Instant creadoEn,
    Instant actualizadoEn,
    List<ItemPedido> items
) {
    public record ItemPedido(long productoId, int cantidad, BigDecimal precioUnitario) {}
}
