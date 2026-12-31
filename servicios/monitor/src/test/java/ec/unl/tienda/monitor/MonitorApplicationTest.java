package ec.unl.tienda.monitor;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;

/** En la base el Monitor solo arranca. */
@SpringBootTest(properties = {"PROCESO=monitor", "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p", "INTERNAL_TOKEN=token", "tienda.monitor.rabbit-activo=false"})
@AutoConfigureMockMvc
class MonitorApplicationTest {

    @TestConfiguration
    static class EnMemoria {

        @Bean
        BusEnMemoria bus() {
            return new BusEnMemoria.Red().nodo("monitor", new RelojProvisional());
        }
    }

    @Autowired
    private MockMvc web;

    @Test
    void arrancaYRespondeHealth() throws Exception {
        web.perform(get("/health")).andExpect(status().isOk());
    }
}
