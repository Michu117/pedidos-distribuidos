package ec.unl.tienda.pedidos.modelo;

/**
 * Estados del pedido (seccion 8.1 de la constitucion).
 * RECIBIDO -> STOCK_RESERVADO -> PAGO_AUTORIZADO -> VALIDADO -> CONFIRMADO.
 * Cualquier fallo lleva a COMPENSANDO -> RECHAZADO.
 */
public enum EstadoPedido {
    RECIBIDO,
    STOCK_RESERVADO,
    PAGO_AUTORIZADO,
    VALIDADO,
    CONFIRMADO,
    COMPENSANDO,
    RECHAZADO
}
