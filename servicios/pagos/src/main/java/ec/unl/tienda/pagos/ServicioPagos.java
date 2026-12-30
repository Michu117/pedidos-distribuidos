package ec.unl.tienda.pagos;

import com.fasterxml.jackson.databind.JsonNode;
import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Cobros de prueba. Un comando repetido devuelve la misma respuesta sin cobrar ni devolver de nuevo.
 * Primero se guarda y despues se responde; el ack sale al terminar, asi que si la base falla el
 * comando vuelve a la cola.
 */
@Service
public class ServicioPagos {

    static final String TARJETA_OK = "tarjeta-ok";
    static final String TARJETA_DESCUADRE = "tarjeta-descuadre";

    private final Bus bus;
    private final PagoRepositorio pagos;

    public ServicioPagos(Bus bus, PagoRepositorio pagos) {
        this.bus = bus;
        this.pagos = pagos;
        bus.escuchar(Tipos.PAGO_AUTORIZAR, this::autorizar);
        bus.escuchar(Tipos.PAGO_REEMBOLSAR, this::reembolsar);
    }

    private void autorizar(Mensaje m) {
        BigDecimal cobro = cobro(m.datos().path("metodo").asText(), m.datos().path("monto"));
        Pago pago = pagos.guardarSiFalta(new Pago(UUID.randomUUID(), m.correlacion(),
                cobro == null ? BigDecimal.ZERO : cobro,
                cobro == null ? Pago.Estado.RECHAZADO : Pago.Estado.AUTORIZADO));

        if (pago.estado() == Pago.Estado.RECHAZADO) {
            bus.enviarNegocio(m.origen(), Tipos.PAGO_RECHAZADO, m.correlacion(),
                    Map.of("motivo", "La tarjeta fue rechazada"));
        } else {
            bus.enviarNegocio(m.origen(), Tipos.PAGO_AUTORIZADO, m.correlacion(),
                    Map.of("pagoId", pago.id(), "montoCobrado", pago.monto()));
        }
    }

    /** Lo que se cobra segun el metodo, o null si se rechaza. */
    private static BigDecimal cobro(String metodo, JsonNode monto) {
        if (!monto.isNumber() || monto.decimalValue().signum() <= 0) {
            return null;
        }
        return switch (metodo) {
            case TARJETA_OK -> monto.decimalValue();
            // Cobra 1,00 de menos para que los validadores lo detecten
            case TARJETA_DESCUADRE -> monto.decimalValue().subtract(BigDecimal.ONE).max(BigDecimal.ZERO);
            default -> null; // tarjeta-rechazada o un metodo desconocido
        };
    }

    private void reembolsar(Mensaje m) {
        String pagoId = m.datos().path("pagoId").asText();
        Pago pago = pagos.delPedido(m.correlacion())
                .filter(p -> p.id().toString().equals(pagoId) && p.estado() != Pago.Estado.RECHAZADO)
                // Decir que se devolvio seria falso: el comando termina en la cola de fallidos
                .orElseThrow(() -> new IllegalStateException(
                        "El pedido " + m.correlacion() + " no tiene un cobro con id " + pagoId));
        pagos.reembolsar(pago.id());
        bus.enviarNegocio(m.origen(), Tipos.PAGO_REEMBOLSADO, m.correlacion(), Map.of("pagoId", pago.id()));
    }
}
