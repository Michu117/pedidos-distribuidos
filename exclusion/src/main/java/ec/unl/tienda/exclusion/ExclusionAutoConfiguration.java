package ec.unl.tienda.exclusion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.ExclusionMutua;
import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.config.ProvisionalesAutoConfiguration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * E2: publica Ricart-Agrawala solo con MUTEX_MODE=ricart.
 */
@AutoConfiguration(before = ProvisionalesAutoConfiguration.class)
@ConditionalOnProperty(name = "MUTEX_MODE", havingValue = "ricart")
public class ExclusionAutoConfiguration {

    @Bean
    public ExclusionMutua exclusionMutua(Bus bus, RelojLamport reloj, DetectorCaidas detector,
                                         @Value("${NODO_ID}") int yo,
                                         @Value("${REENVIO_REQUEST_MS:1000}") long reenvioMs) {
        return new RicartAgrawala(bus, reloj, detector, yo, reenvioMs);
    }
}
