package ec.unl.tienda.validacion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.simulado.ValidacionSimulada;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Provisional: se borra cuando GeneralesBizantinos este escrita y sus pruebas pasen. */
@Configuration
@ConditionalOnProperty(name = "validacion.simulada", havingValue = "true")
public class SimuladoConfig {

    @Bean
    public ValidacionSimulada validacionSimulada(Bus bus) {
        return new ValidacionSimulada(bus);
    }
}
