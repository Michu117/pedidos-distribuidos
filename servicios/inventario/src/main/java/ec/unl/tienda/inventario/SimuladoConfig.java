package ec.unl.tienda.inventario;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.simulado.InventarioSimulado;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** E2: borra esta clase cuando tu version real responda los mismos mensajes. */
@Configuration
public class SimuladoConfig {

    @Bean
    public InventarioSimulado inventarioSimulado(Bus bus) {
        return new InventarioSimulado(bus);
    }
}
