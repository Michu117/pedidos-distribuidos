package ec.unl.tienda.eleccion;

import ec.unl.tienda.comun.config.ProvisionalesAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * E3: aqui se publican {@code DetectorLatidos} y {@code Bully} con dos metodos {@code @Bean} que
 * devuelvan {@code DetectorCaidas} y {@code Eleccion}. Las provisionales dejan de usarse solas.
 */
@AutoConfiguration(before = ProvisionalesAutoConfiguration.class)
@ConditionalOnProperty("NODOS_PEDIDOS")
public class EleccionAutoConfiguration {
}
