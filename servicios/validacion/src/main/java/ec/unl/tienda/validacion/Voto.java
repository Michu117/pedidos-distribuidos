package ec.unl.tienda.validacion;

import com.fasterxml.jackson.databind.JsonNode;
import ec.unl.tienda.comun.Tipos;
import java.math.BigDecimal;

/**
 * Voto propio de un validador. Depende solo del mensaje, nunca de la hora ni de datos del
 * validador: todos los leales deben votar igual ante la misma solicitud.
 */
final class Voto {

    private Voto() {
    }

    /** APROBAR si las cantidades son mayores que 0, el total cuadra y se cobro exactamente ese total. */
    static String calcular(JsonNode solicitud) {
        JsonNode items = solicitud.path("items");
        if (!items.isArray() || items.isEmpty()
                || !solicitud.path("total").isNumber() || !solicitud.path("montoCobrado").isNumber()) {
            return Tipos.RECHAZAR;
        }
        BigDecimal suma = BigDecimal.ZERO;
        for (JsonNode item : items) {
            if (!item.path("cantidad").isIntegralNumber() || item.path("cantidad").longValue() <= 0
                    || !item.path("precioUnitario").isNumber()) {
                return Tipos.RECHAZAR;
            }
            suma = suma.add(item.path("precioUnitario").decimalValue().multiply(item.path("cantidad").decimalValue()));
        }
        BigDecimal total = solicitud.path("total").decimalValue();
        // compareTo y no equals: en BigDecimal, 10.0 y 10.00 son distintos para equals
        boolean cuadra = suma.compareTo(total) == 0
                && solicitud.path("montoCobrado").decimalValue().compareTo(total) == 0;
        return cuadra ? Tipos.APROBAR : Tipos.RECHAZAR;
    }
}
