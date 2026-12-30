package ec.unl.tienda.reloj;

import ec.unl.tienda.comun.config.ProvisionalesAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;

/**
 * E1: aqui se publica {@code RelojLamportImpl} con un metodo {@code @Bean} que devuelva
 * {@code RelojLamport}. Al hacerlo, el contador provisional deja de usarse en todos los servicios.
 */
@AutoConfiguration(before = ProvisionalesAutoConfiguration.class)
public class RelojAutoConfiguration {
}
