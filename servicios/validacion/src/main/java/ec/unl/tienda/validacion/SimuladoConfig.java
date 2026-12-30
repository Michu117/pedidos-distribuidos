package ec.unl.tienda.validacion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.simulado.ValidacionSimulada;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** E4: borra esta clase cuando tu version real responda los mismos mensajes. */
@Configuration
public class SimuladoConfig {

    @Bean
    public ValidacionSimulada validacionSimulada(Bus bus) {
        return new ValidacionSimulada(bus);
    }
}
