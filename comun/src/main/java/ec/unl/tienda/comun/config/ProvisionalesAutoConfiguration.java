package ec.unl.tienda.comun.config;

import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Eleccion;
import ec.unl.tienda.comun.ExclusionMutua;
import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.provisional.DetectorProvisional;
import ec.unl.tienda.comun.provisional.EleccionProvisional;
import ec.unl.tienda.comun.provisional.ExclusionProvisional;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Versiones provisionales de los algoritmos. Cada una desaparece sola cuando el modulo de su
 * responsable publica la real en su propia autoconfiguracion ({@code RelojAutoConfiguration},
 * {@code ExclusionAutoConfiguration} o {@code EleccionAutoConfiguration}), que se evalua antes.
 *
 * <p>El detector, la eleccion y la exclusion solo existen en los procesos que reciben
 * NODOS_PEDIDOS y MUTEX_MODE, es decir, en Pedidos.
 */
@AutoConfiguration
public class ProvisionalesAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(RelojLamport.class)
    public RelojProvisional relojProvisional() {
        return new RelojProvisional();
    }

    @Bean
    @ConditionalOnProperty("NODOS_PEDIDOS")
    @ConditionalOnMissingBean(DetectorCaidas.class)
    public DetectorProvisional detectorProvisional(@Value("${NODO_ID}") int yo,
                                                   @Value("${NODOS_PEDIDOS}") List<Integer> nodos) {
        return new DetectorProvisional(yo, nodos);
    }

    @Bean
    @ConditionalOnProperty("NODOS_PEDIDOS")
    @ConditionalOnMissingBean(Eleccion.class)
    public EleccionProvisional eleccionProvisional(@Value("${NODO_ID}") int yo) {
        return new EleccionProvisional(yo);
    }

    /** No depende de que falte la real: se elige con MUTEX_MODE. */
    @Bean
    @ConditionalOnProperty(name = "MUTEX_MODE", havingValue = "ninguno")
    public ExclusionMutua exclusionProvisional() {
        return new ExclusionProvisional();
    }
}
