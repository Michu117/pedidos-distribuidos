package ec.unl.tienda.pagos;

import java.math.BigDecimal;
import java.util.UUID;

/** Una fila de la tabla pagos. */
public record Pago(UUID id, String pedidoId, BigDecimal monto, Estado estado) {

    public enum Estado { AUTORIZADO, RECHAZADO, REEMBOLSADO }
}
