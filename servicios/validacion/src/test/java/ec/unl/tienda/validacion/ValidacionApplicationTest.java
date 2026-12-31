package ec.unl.tienda.validacion;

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
@SpringBootTest(properties = {"PROCESO=validacion-1", "NODO_ID=1", "TRAIDOR=false",
        "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p", "INTERNAL_TOKEN=token",
        "SESION_CLAVE=clave-de-prueba-de-al-menos-32-caracteres"})
class ValidacionApplicationTest {

    @TestConfiguration
    static class EnMemoria {

        @Bean
        BusEnMemoria.Red red() {
            return new BusEnMemoria.Red();
        }

        @Bean
        BusEnMemoria bus(BusEnMemoria.Red red) {
            return red.nodo("validacion-1", new RelojProvisional());
        }
    }

    @Autowired
    private BusEnMemoria.Red red;

    @Test
    void arrancaYRespondeAPedidos() throws Exception {
        BlockingQueue<Mensaje> respuestas = new LinkedBlockingQueue<>();
        BusEnMemoria pedidos = red.nodo("pedidos-1", new RelojProvisional());
        pedidos.escuchar(Tipos.VALIDACION_DECIDIDA, respuestas::add);

        pedidos.enviarNodo("validacion-1", Tipos.VALIDACION_SOLICITAR, "p1", Map.of());

        Mensaje respuesta = respuestas.poll(5, TimeUnit.SECONDS);
        assertThat(respuesta).isNotNull();
        assertThat(respuesta.correlacion()).isEqualTo("p1");
    }
}
