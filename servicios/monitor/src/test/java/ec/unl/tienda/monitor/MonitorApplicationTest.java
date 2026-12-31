package ec.unl.tienda.monitor;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import ec.unl.tienda.comun.web.FirmaSesion;
import ec.unl.tienda.comun.web.Usuario;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;

/** En la base el Monitor solo arranca. */
@SpringBootTest(properties = {"PROCESO=monitor", "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p", "INTERNAL_TOKEN=token",
        "SESION_CLAVE=clave-de-prueba-de-al-menos-32-caracteres", "tienda.monitor.rabbit-activo=false"})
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

    @Test
    void elPanelEsSoloParaAdministradores() throws Exception {
        for (String ruta : new String[] {"/api/monitor/nodos", "/api/monitor/exportar", "/ws/monitor"}) {
            web.perform(get(ruta).header("X-Internal-Token", "token")).andExpect(status().isUnauthorized());
            web.perform(get(ruta).header("X-Internal-Token", "token").cookie(sesion("cliente")))
                    .andExpect(status().isForbidden());
        }
        web.perform(get("/api/monitor/nodos").header("X-Internal-Token", "token").cookie(sesion("admin")))
                .andExpect(status().isOk());
    }

    private static Cookie sesion(String rol) {
        return new Cookie("sesion", new FirmaSesion("clave-de-prueba-de-al-menos-32-caracteres")
                .crear(new Usuario("alguien", rol), Instant.now()));
    }
}
