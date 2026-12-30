package ec.unl.tienda.comun.simulado;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.provisional.PiezaSimulada;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/** Autoriza siempre el monto exacto, sin mirar el metodo, y acepta reembolsos. Lo reemplaza E4. */
public class PagosSimulado implements PiezaSimulada {

    public PagosSimulado(Bus bus) {
        bus.escuchar(Tipos.PAGO_AUTORIZAR, m -> bus.enviarNegocio(m.origen(), Tipos.PAGO_AUTORIZADO, m.correlacion(),
                Map.of("pagoId", pagoDe(m.correlacion()), "montoCobrado", m.datos().path("monto"))));
        bus.escuchar(Tipos.PAGO_REEMBOLSAR, m -> bus.enviarNegocio(m.origen(), Tipos.PAGO_REEMBOLSADO, m.correlacion(),
                Map.of("pagoId", m.datos().path("pagoId"))));
    }

    /** El mismo pedido recibe siempre el mismo pago, aunque el comando se repita. */
    private static String pagoDe(String pedido) {
        return UUID.nameUUIDFromBytes(("pago:" + pedido).getBytes(StandardCharsets.UTF_8)).toString();
    }
}
