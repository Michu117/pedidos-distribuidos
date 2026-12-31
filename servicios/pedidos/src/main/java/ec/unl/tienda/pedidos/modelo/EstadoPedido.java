package ec.unl.tienda.pedidos.modelo;

/**
 * Estados del pedido (constitucion, seccion 8.1).
 * RECIBIDO, STOCK_RESERVADO, PAGO_AUTORIZADO, VALIDADO, CONFIRMADO; o COMPENSANDO y RECHAZADO.
 */
public enum EstadoPedido {
    RECIBIDO, STOCK_RESERVADO, PAGO_AUTORIZADO, VALIDADO, CONFIRMADO, COMPENSANDO, RECHAZADO;

    public boolean esFinal() {
        return this == CONFIRMADO || this == RECHAZADO;
    }
}
