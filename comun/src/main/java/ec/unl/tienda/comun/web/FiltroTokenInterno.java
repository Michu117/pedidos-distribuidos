package ec.unl.tienda.comun.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Solo acepta peticiones con el X-Internal-Token que agrega el gateway. Cubre la API y la apertura
 * del WebSocket. /health queda libre para revisar la red.
 */
@Order(1)
public class FiltroTokenInterno extends OncePerRequestFilter {

    public static final String ENCABEZADO = "X-Internal-Token";

    private final byte[] esperado;

    public FiltroTokenInterno(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Falta INTERNAL_TOKEN");
        }
        this.esperado = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest peticion) {
        return "/health".equals(peticion.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest peticion, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        String enviado = peticion.getHeader(ENCABEZADO);
        if (enviado == null || !MessageDigest.isEqual(esperado, enviado.getBytes(StandardCharsets.UTF_8))) {
            respuesta.setStatus(HttpServletResponse.SC_FORBIDDEN);
            respuesta.setContentType(MediaType.APPLICATION_JSON_VALUE);
            respuesta.setCharacterEncoding(StandardCharsets.UTF_8.name());
            respuesta.getWriter().write(
                    "{\"error\":\"TOKEN_INVALIDO\",\"mensaje\":\"Falta el token interno o no es correcto\"}");
            return;
        }
        cadena.doFilter(peticion, respuesta);
    }
}
