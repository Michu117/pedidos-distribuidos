package ec.unl.tienda.eleccion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Eleccion;
import ec.unl.tienda.comun.config.ProvisionalesAutoConfiguration;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * E3: publica {@link DetectorLatidos} y {@link Bully}. Las versiones provisionales dejan de usarse
 * solas. Los tiempos se pueden cambiar con variables; por defecto son los de la constitucion.
 */
@AutoConfiguration(before = ProvisionalesAutoConfiguration.class)
@ConditionalOnProperty("NODOS_PEDIDOS")
public class EleccionAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(DetectorCaidas.class)
    DetectorLatidos detectorLatidos(Bus bus, @Value("${NODO_ID}") int yo,
                                    @Value("${NODOS_PEDIDOS}") List<Integer> nodos,
                                    @Value("${LATIDO_MS:1000}") long latidoMs,
                                    @Value("${CAIDA_MS:4000}") long caidaMs,
                                    @Value("${INGRESO_MS:4000}") long ingresoMs) {
        return new DetectorLatidos(bus, yo, nodos, new DetectorLatidos.Tiempos(
                Duration.ofMillis(latidoMs), Duration.ofMillis(caidaMs), Duration.ofMillis(ingresoMs)));
    }

    @Bean
    @ConditionalOnMissingBean(Eleccion.class)
    Bully bully(Bus bus, @Value("${NODO_ID}") int yo, @Value("${NODOS_PEDIDOS}") List<Integer> nodos,
                DetectorCaidas detector, @Value("${ESPERA_OK_MS:2000}") long okMs,
                @Value("${ESPERA_COORDINATOR_MS:4000}") long coordinadorMs) {
        Bully bully = new Bully(bus, yo, nodos, detector,
                new Bully.Tiempos(Duration.ofMillis(okMs), Duration.ofMillis(coordinadorMs)));
        if (detector instanceof DetectorLatidos latidos) {
            latidos.anunciar(bully::coordinador);
        }
        return bully;
    }
}
