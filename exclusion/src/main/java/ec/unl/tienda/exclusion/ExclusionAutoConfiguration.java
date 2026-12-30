package ec.unl.tienda.exclusion;

import ec.unl.tienda.comun.config.ProvisionalesAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * E2: aqui se publica {@code RicartAgrawala} con un metodo {@code @Bean} que devuelva
 * {@code ExclusionMutua}. Solo se activa con MUTEX_MODE=ricart.
 */
@AutoConfiguration(before = ProvisionalesAutoConfiguration.class)
@ConditionalOnProperty(name = "MUTEX_MODE", havingValue = "ricart")
public class ExclusionAutoConfiguration {
}
