package ec.unl.tienda.comun.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class FiltroSesionTest {

    private static final Usuario ANA = new Usuario("ana", Usuario.CLIENTE);
    private static final Usuario JEFE = new Usuario("jefe", Usuario.ADMIN);

    private final FirmaSesion firma = new FirmaSesion("clave-de-prueba-de-al-menos-32-caracteres");
    private final FiltroSesion filtro = new FiltroSesion(firma, new String[] {"/api/productos"},
            new String[] {"/api/pedidos", "/api/pedidos/{id}"});

    /** 200 si la peticion llega al controlador. */
    private int pedir(String ruta, String token) throws Exception {
        MockHttpServletRequest peticion = new MockHttpServletRequest("GET", ruta);
        if (token != null) {
            peticion.setCookies(new Cookie(FiltroSesion.COOKIE, token));
        }
        MockHttpServletResponse respuesta = new MockHttpServletResponse();
        filtro.doFilter(peticion, respuesta, new MockFilterChain());
        return respuesta.getStatus();
    }

    private String token(Usuario usuario) {
        return firma.crear(usuario, Instant.now());
    }

    @Test
    void cadaRutaPideLoQueLeToca() throws Exception {
        assertThat(pedir("/health", null)).isEqualTo(200);
        assertThat(pedir("/api/productos", null)).isEqualTo(200);
        assertThat(pedir("/api/pedidos", null)).isEqualTo(401);
        assertThat(pedir("/api/pedidos/1", token(ANA))).isEqualTo(200);
        assertThat(pedir("/ws/monitor", null)).isEqualTo(401);
        assertThat(pedir("/ws/monitor", token(ANA))).isEqualTo(403);
        assertThat(pedir("/ws/monitor", token(JEFE))).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/productos/1/reiniciar", "/api/productos/", "//api/productos/1/reiniciar",
            "/api/productos/1/reiniciar;x=/api/productos", "/api/pedidos/1/otra", "/ruta/nueva"})
    void loQueNoEstaEnLaListaEsSoloParaAdmin(String ruta) throws Exception {
        assertThat(pedir(ruta, token(ANA))).isEqualTo(403);
    }

    @Test
    void unaSesionVencidaNoSirve() throws Exception {
        Instant hace = Instant.now().minus(FirmaSesion.DURACION);
        assertThat(pedir("/api/pedidos", firma.crear(ANA, hace.minusSeconds(1)))).isEqualTo(401);
        assertThat(pedir("/api/pedidos", firma.crear(ANA, hace.plus(Duration.ofMinutes(1))))).isEqualTo(200);
    }

    @Test
    void unaSesionCambiadaNoSirve() throws Exception {
        String[] partes = token(ANA).split("\\.");
        String datos = texto("{\"sub\":\"ana\",\"rol\":\"admin\",\"exp\":9999999999}");
        String sinFirma = texto("{\"alg\":\"none\",\"typ\":\"JWT\"}") + "." + datos + ".";
        assertThat(pedir("/api/pedidos", partes[0] + "." + datos + "." + partes[2])).isEqualTo(401);
        assertThat(pedir("/api/pedidos", sinFirma)).isEqualTo(401);
        assertThat(pedir("/api/pedidos", "a.b")).isEqualTo(401);
        assertThat(pedir("/api/pedidos", partes[0] + ".%%%.%%%")).isEqualTo(401);
        String deOtro = new FirmaSesion("otra-clave-distinta-de-32-caracteres-o-mas").crear(JEFE, Instant.now());
        assertThat(pedir("/api/pedidos", deOtro)).isEqualTo(401);
    }

    @Test
    void noArrancaConUnaClaveCorta() {
        assertThatThrownBy(() -> new FirmaSesion("corta")).isInstanceOf(IllegalArgumentException.class);
    }

    private static String texto(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
