package ec.unl.tienda.usuarios;

import ec.unl.tienda.comun.web.ErrorApi;
import ec.unl.tienda.comun.web.FiltroSesion;
import ec.unl.tienda.comun.web.FirmaSesion;
import ec.unl.tienda.comun.web.Usuario;
import ec.unl.tienda.usuarios.UsuarioRepositorio.Cuenta;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Registro, inicio y cierre de sesion. La sesion viaja en una cookie que JavaScript no puede leer. */
@RestController
@RequestMapping("/api/usuarios")
public class UsuarioControlador {

    private static final Logger log = LoggerFactory.getLogger(UsuarioControlador.class);

    /** Sin toString con la clave: un registro de depuracion no debe mostrarla. */
    public record Credenciales(String usuario, String clave) {
        @Override
        public String toString() {
            return "Credenciales[" + usuario + "]";
        }
    }

    public record Respuesta(String usuario, String rol) {
    }

    private final UsuarioRepositorio usuarios;
    private final FirmaSesion firma;

    public UsuarioControlador(UsuarioRepositorio usuarios, FirmaSesion firma) {
        this.usuarios = usuarios;
        this.firma = firma;
    }

    /** Crea un cliente y lo deja dentro. */
    @PostMapping("/registro")
    public ResponseEntity<Respuesta> registrar(@RequestBody Credenciales datos) {
        String nombre = Claves.normalizar(datos.usuario());
        exigir(Claves.nombreValido(nombre), Claves.REGLA_NOMBRE);
        exigir(Claves.claveValida(datos.clave()), Claves.REGLA_CLAVE);
        if (!usuarios.crear(new Cuenta(nombre, Claves.cifrar(datos.clave()), Usuario.CLIENTE))) {
            throw new ErrorApi(HttpStatus.CONFLICT, "USUARIO_EN_USO", "Ese usuario ya existe");
        }
        return abrir(HttpStatus.CREATED, new Usuario(nombre, Usuario.CLIENTE));
    }

    /** El mismo error si falla el usuario o la clave. */
    @PostMapping("/entrar")
    public ResponseEntity<Respuesta> entrar(@RequestBody Credenciales datos) {
        Cuenta cuenta = usuarios.buscar(Claves.normalizar(datos.usuario())).orElse(null);
        String clave = Claves.claveValida(datos.clave()) ? datos.clave() : "";
        if (!Claves.coincide(clave, cuenta == null ? null : cuenta.claveHash())) {
            throw new ErrorApi(HttpStatus.UNAUTHORIZED, "CREDENCIALES_INVALIDAS", "El usuario o la clave no son correctos");
        }
        return abrir(HttpStatus.OK, new Usuario(cuenta.nombre(), cuenta.rol()));
    }

    @PostMapping("/salir")
    public ResponseEntity<Void> salir() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).build();
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Map<String, String>> sinBase(DataAccessException e) {
        log.error("La base de usuarios no responde", e);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "SERVICIO_NO_DISPONIBLE",
                "mensaje", "Ahora no se puede iniciar sesion ni crear cuentas"));
    }

    private ResponseEntity<Respuesta> abrir(HttpStatus estado, Usuario usuario) {
        return ResponseEntity.status(estado)
                .header(HttpHeaders.SET_COOKIE, cookie(firma.crear(usuario, Instant.now()), FirmaSesion.DURACION))
                .body(new Respuesta(usuario.nombre(), usuario.rol()));
    }

    /** Sin Secure, porque en las 4 PCs se entra por http. SameSite evita que otra pagina use la sesion. */
    private static String cookie(String valor, Duration duracion) {
        return ResponseCookie.from(FiltroSesion.COOKIE, valor).httpOnly(true).sameSite("Strict").path("/")
                .maxAge(duracion).build().toString();
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new ErrorApi(HttpStatus.BAD_REQUEST, "PETICION_INVALIDA", mensaje);
        }
    }
}
