package ec.unl.tienda.comun.config;

import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Versiones provisionales de los algoritmos. Cada una desaparece sola cuando el modulo de su
 * responsable publica la real.
 */
@AutoConfiguration
public class ProvisionalesAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(RelojLamport.class)
    public RelojProvisional relojProvisional() {
        return new RelojProvisional();
    }
}
