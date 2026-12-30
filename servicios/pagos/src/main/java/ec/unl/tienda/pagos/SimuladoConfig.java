package ec.unl.tienda.pagos;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.simulado.PagosSimulado;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** E4: borra esta clase cuando tu version real responda los mismos mensajes. */
@Configuration
public class SimuladoConfig {

    @Bean
    public PagosSimulado pagosSimulado(Bus bus) {
        return new PagosSimulado(bus);
    }
}
