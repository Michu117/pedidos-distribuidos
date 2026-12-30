package ec.unl.tienda.pagos;

import static org.assertj.core.api.Assertions.assertThat;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** El servicio arranca sin RabbitMQ ni bases, con BusEnMemoria, y su pieza responde. */
@SpringBootTest(properties = {"PROCESO=pagos", "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p", "INTERNAL_TOKEN=token", "DB_URL=jdbc:postgresql://ninguno/x", "DB_USER=u", "DB_PASS=p"})
class PagosApplicationTest {

    @TestConfiguration
    static class EnMemoria {

        @Bean
        BusEnMemoria.Red red() {
            return new BusEnMemoria.Red();
        }

        @Bean
        BusEnMemoria bus(BusEnMemoria.Red red) {
            return red.nodo("pagos", new RelojProvisional());
        }
    }

    @Autowired
    private BusEnMemoria.Red red;

    @Test
    void arrancaYRespondeAPedidos() throws Exception {
        BlockingQueue<Mensaje> respuestas = new LinkedBlockingQueue<>();
        BusEnMemoria pedidos = red.nodo("pedidos-1", new RelojProvisional());
        pedidos.escuchar(Tipos.PAGO_AUTORIZADO, respuestas::add);

        pedidos.enviarNegocio("pagos", Tipos.PAGO_AUTORIZAR, "p1", Map.of("monto", 10, "metodo", "tarjeta-ok"));

        Mensaje respuesta = respuestas.poll(5, TimeUnit.SECONDS);
        assertThat(respuesta).isNotNull();
        assertThat(respuesta.correlacion()).isEqualTo("p1");
    }
}
