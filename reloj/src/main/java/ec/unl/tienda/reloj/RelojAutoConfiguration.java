package ec.unl.tienda.reloj;

import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.config.ProvisionalesAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Registra el reloj de Lamport antes de la configuracion provisional.
 */
@AutoConfiguration(before = ProvisionalesAutoConfiguration.class)
public class RelojAutoConfiguration {

    @Bean
    public RelojLamport relojLamport() {
        return new RelojLamportImpl();
    }
}
