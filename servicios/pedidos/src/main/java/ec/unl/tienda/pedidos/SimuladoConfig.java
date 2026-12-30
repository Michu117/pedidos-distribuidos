package ec.unl.tienda.pedidos;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.simulado.PedidosSimulado;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** E3: borra esta clase y {@link CompraSimuladaController} cuando tu version real reciba pedidos. */
@Configuration
public class SimuladoConfig {

    @Bean
    public PedidosSimulado pedidosSimulado(Bus bus, @Value("${NODO_ID}") int nodo) {
        return new PedidosSimulado(bus, nodo);
    }
}
