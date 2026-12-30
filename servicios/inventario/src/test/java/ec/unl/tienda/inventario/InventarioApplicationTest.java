package ec.unl.tienda.inventario;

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
@SpringBootTest(properties = {"PROCESO=inventario", "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p", "INTERNAL_TOKEN=token", "DB_URL=jdbc:postgresql://ninguno/x", "DB_USER=u", "DB_PASS=p", "REDIS_HOST=ninguno", "REDIS_PASS=p"})
class InventarioApplicationTest {

    @TestConfiguration
    static class EnMemoria {

        @Bean
        BusEnMemoria.Red red() {
            return new BusEnMemoria.Red();
        }

        @Bean
        BusEnMemoria bus(BusEnMemoria.Red red) {
            return red.nodo("inventario", new RelojProvisional());
        }
    }

    @Autowired
    private BusEnMemoria.Red red;

    @Test
    void arrancaYRespondeAPedidos() throws Exception {
        BlockingQueue<Mensaje> respuestas = new LinkedBlockingQueue<>();
        BusEnMemoria pedidos = red.nodo("pedidos-1", new RelojProvisional());
        pedidos.escuchar(Tipos.INVENTARIO_STOCK, respuestas::add);

        pedidos.enviarNegocio("inventario", Tipos.INVENTARIO_CONSULTAR, "p1", Map.of("productoId", 7));

        Mensaje respuesta = respuestas.poll(5, TimeUnit.SECONDS);
        assertThat(respuesta).isNotNull();
        assertThat(respuesta.correlacion()).isEqualTo("p1");
    }
}
