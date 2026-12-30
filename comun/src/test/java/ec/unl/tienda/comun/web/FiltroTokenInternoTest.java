package ec.unl.tienda.comun.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class FiltroTokenInternoTest {

    private static final String TOKEN = "token-de-prueba";

    private final MockHttpServletResponse respuesta = new MockHttpServletResponse();

    private boolean pasa(String ruta, String token) throws Exception {
        MockHttpServletRequest peticion = new MockHttpServletRequest("GET", ruta);
        if (token != null) {
            peticion.addHeader(FiltroTokenInterno.ENCABEZADO, token);
        }
        MockFilterChain cadena = new MockFilterChain();
        new FiltroTokenInterno(TOKEN).doFilter(peticion, respuesta, cadena);
        return cadena.getRequest() != null;
    }

    @Test
    void conElTokenPasa() throws Exception {
        assertThat(pasa("/api/pedidos", TOKEN)).isTrue();
    }

    @Test
    void sinTokenResponde403() throws Exception {
        assertThat(pasa("/api/pedidos", null)).isFalse();
        assertThat(respuesta.getStatus()).isEqualTo(403);
        assertThat(respuesta.getContentAsString()).contains("\"error\":\"TOKEN_INVALIDO\"");
    }

    @Test
    void conOtroTokenResponde403() throws Exception {
        assertThat(pasa("/ws/monitor", "otro")).isFalse();
        assertThat(respuesta.getStatus()).isEqualTo(403);
    }

    @Test
    void healthNoPideToken() throws Exception {
        assertThat(pasa("/health", null)).isTrue();
    }

    @Test
    void noArrancaSinToken() {
        assertThatThrownBy(() -> new FiltroTokenInterno(" ")).isInstanceOf(IllegalArgumentException.class);
    }
}
