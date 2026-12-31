package ec.unl.tienda.comun.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Comprueba la sesion de la cookie y deja al usuario en el atributo {@link #USUARIO}. Cada servicio
 * dice en su application.yml que rutas son libres y cuales piden sesion. Todo lo demas, incluido el
 * WebSocket, es solo para admin: una ruta nueva nunca queda abierta por olvido.
 */
@Order(2)
public class FiltroSesion extends OncePerRequestFilter {

    public static final String COOKIE = "sesion";
    public static final String USUARIO = "tienda.usuario";

    private final FirmaSesion firma;
    private final List<PathPattern> libres;
    private final List<PathPattern> conSesion;

    public FiltroSesion(FirmaSesion firma, String[] libres, String[] conSesion) {
        this.firma = firma;
        this.libres = patrones(libres);
        this.conSesion = patrones(conSesion);
    }

    private static List<PathPattern> patrones(String[] rutas) {
        return Arrays.stream(rutas).map(r -> PathPatternParser.defaultInstance.parse(r.trim())).toList();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest peticion) {
        return "/health".equals(peticion.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest peticion, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        Optional<Usuario> usuario = usuario(peticion);
        usuario.ifPresent(u -> peticion.setAttribute(USUARIO, u));
        // La misma lectura de la ruta que hace Spring MVC para elegir el controlador
        PathContainer ruta = ServletRequestPathUtils.parse(peticion).pathWithinApplication();
        if (!coincide(libres, ruta)) {
            if (usuario.isEmpty()) {
                rechazar(respuesta, HttpServletResponse.SC_UNAUTHORIZED, "SIN_SESION", "Inicia sesion para continuar");
                return;
            }
            if (!usuario.get().esAdmin() && !coincide(conSesion, ruta)) {
                rechazar(respuesta, HttpServletResponse.SC_FORBIDDEN, "SOLO_ADMIN", "Solo puede hacerlo un administrador");
                return;
            }
        }
        cadena.doFilter(peticion, respuesta);
    }

    private Optional<Usuario> usuario(HttpServletRequest peticion) {
        Cookie[] cookies = peticion.getCookies() == null ? new Cookie[0] : peticion.getCookies();
        return Arrays.stream(cookies).filter(c -> COOKIE.equals(c.getName())).findFirst()
                .flatMap(c -> firma.leer(c.getValue(), Instant.now()));
    }

    private static boolean coincide(List<PathPattern> patrones, PathContainer ruta) {
        return patrones.stream().anyMatch(p -> p.matches(ruta));
    }

    private static void rechazar(HttpServletResponse respuesta, int estado, String codigo, String mensaje)
            throws IOException {
        respuesta.setStatus(estado);
        respuesta.setContentType(MediaType.APPLICATION_JSON_VALUE);
        respuesta.setCharacterEncoding(StandardCharsets.UTF_8.name());
        respuesta.getWriter().write("{\"error\":\"%s\",\"mensaje\":\"%s\"}".formatted(codigo, mensaje));
    }
}
