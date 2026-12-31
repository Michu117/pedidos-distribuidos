package ec.unl.tienda.eleccion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Eleccion;
import ec.unl.tienda.comun.config.ProvisionalesAutoConfiguration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * E3: publica {@link DetectorLatidos} y {@link Bully} como beans de Spring.
 * Las provisionales dejan de usarse solas gracias a {@code @ConditionalOnMissingBean}.
 */
@AutoConfiguration(before = ProvisionalesAutoConfiguration.class)
@ConditionalOnProperty("NODOS_PEDIDOS")
public class EleccionAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(DetectorCaidas.class)
    DetectorCaidas detectorLatidos(Bus bus,
                                   @Value("${NODO_ID}") int yo,
                                   @Value("${NODOS_PEDIDOS}") List<Integer> nodos) {
        return new DetectorLatidos(bus, yo, nodos);
    }

    @Bean
    @ConditionalOnMissingBean(Eleccion.class)
    Eleccion bully(Bus bus,
                   @Value("${NODO_ID}") int yo,
                   List<Integer> nodos,
                   DetectorCaidas detector) {
        return new Bully(bus, yo, nodos, detector);
    }
}
