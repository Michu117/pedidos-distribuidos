package ec.unl.tienda.validacion;

import ec.unl.tienda.comun.Bus;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Conecta el validador con el bus y lee su configuracion. */
@Configuration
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
