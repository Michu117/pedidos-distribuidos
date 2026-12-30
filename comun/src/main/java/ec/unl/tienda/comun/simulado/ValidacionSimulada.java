package ec.unl.tienda.comun.simulado;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.provisional.PiezaSimulada;
import java.util.Map;
import java.util.TreeMap;

/** Un validador que siempre aprueba, sin hablar con los otros. Lo reemplaza E4 con OM(1). */
public class ValidacionSimulada implements PiezaSimulada {

    private static final Map<String, String> VOTOS = new TreeMap<>(Map.of(
            "1", Tipos.APROBAR, "2", Tipos.APROBAR, "3", Tipos.APROBAR, "4", Tipos.APROBAR));

    public ValidacionSimulada(Bus bus) {
        bus.escuchar(Tipos.VALIDACION_SOLICITAR, m -> bus.enviarNegocio(m.origen(), Tipos.VALIDACION_DECIDIDA,
                m.correlacion(), Map.of("decision", Tipos.APROBAR, "votos", VOTOS)));
    }
}
