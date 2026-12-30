package ec.unl.tienda.validacion;

import ec.unl.tienda.comun.Bus;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** El validador real. Se activa con validacion.simulada=false en application.yml. */
@Configuration
@ConditionalOnProperty(name = "validacion.simulada", havingValue = "false")
public class ValidadorConfig {

    @Bean
    public Traidor traidor(@Value("${TRAIDOR}") boolean activo) {
        return new Traidor(activo);
    }

    @Bean
    public Validador validador(Bus bus, @Value("${NODO_ID}") int yo, Traidor traidor,
                               @Value("${validacion.ronda}") Duration ronda) {
        return new Validador(bus, yo, traidor, ronda);
    }
}
