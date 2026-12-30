package ec.unl.tienda.pedidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import ec.unl.tienda.comun.simulado.InventarioSimulado;
import ec.unl.tienda.comun.simulado.PagosSimulado;
import ec.unl.tienda.comun.simulado.ValidacionSimulada;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Pedidos arranca sin RabbitMQ ni bases y una compra por HTTP llega hasta el final. */
@SpringBootTest(properties = {"PROCESO=pedidos-1", "NODO_ID=1", "NODOS_PEDIDOS=1,2,3,4", "MUTEX_MODE=ninguno",
        "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p", "INTERNAL_TOKEN=token",
        "DB_URL=jdbc:postgresql://ninguno/x", "DB_USER=u", "DB_PASS=p", "REDIS_HOST=ninguno", "REDIS_PASS=p"})
@AutoConfigureMockMvc
class PedidosApplicationTest {

    @TestConfiguration
    static class EnMemoria {

        @Bean
        BusEnMemoria.Red red() {
            BusEnMemoria.Red red = new BusEnMemoria.Red();
            new InventarioSimulado(red.nodo("inventario", new RelojProvisional()));
            new PagosSimulado(red.nodo("pagos", new RelojProvisional()));
            for (int i = 1; i <= 4; i++) {
                new ValidacionSimulada(red.nodo("validacion-" + i, new RelojProvisional()));
            }
            return red;
        }

        @Bean
        BusEnMemoria bus(BusEnMemoria.Red red) {
            return red.nodo("pedidos-1", new RelojProvisional());
        }
    }

    @Autowired
    private MockMvc web;
    @Autowired
    private BusEnMemoria.Red red;

    private static MockHttpServletRequestBuilder compra(String cuerpo) {
        return post("/api/pedidos").header("X-Internal-Token", "token").header("Idempotency-Key", "k1")
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo);
    }

    @Test
    void unaCompraResponde202YTermina() throws Exception {
        web.perform(compra("{\"items\":[{\"productoId\":7,\"cantidad\":2}],\"metodo\":\"tarjeta-ok\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pedidoId").isNotEmpty())
                .andExpect(jsonPath("$.estado").value("RECIBIDO"));

        for (int i = 0; i < 200 && !confirmado(); i++) {
            Thread.sleep(25);
        }
        assertThat(confirmado()).isTrue();
    }

    private boolean confirmado() {
        return red.trazas("ESTADO_PEDIDO").stream()
                .anyMatch(m -> m.datos().path("detalle").path("estado").asText().equals("CONFIRMADO"));
    }

    @Test
    void losErroresTienenElFormatoComun() throws Exception {
        web.perform(compra("{\"items\":[],\"metodo\":\"tarjeta-ok\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("PETICION_INVALIDA")).andExpect(jsonPath("$.mensaje").isNotEmpty());
        web.perform(compra("esto no es json")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("PETICION_INVALIDA"));
        web.perform(get("/api/no-existe").header("X-Internal-Token", "token")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NO_ENCONTRADO"));
        web.perform(get("/api/pedidos")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("TOKEN_INVALIDO"));
    }

    @Test
    void healthRespondeSinToken() throws Exception {
        web.perform(get("/health")).andExpect(status().isOk()).andExpect(jsonPath("$.proceso").value("pedidos-1"));
    }
}
