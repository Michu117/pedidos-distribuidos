package ec.unl.tienda.usuarios;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Reglas del nombre y la clave, y su cifrado con BCrypt. */
final class Claves {

    static final String REGLA_NOMBRE = "El usuario lleva de 3 a 30 letras sin tilde, numeros, punto o guion";
    static final String REGLA_CLAVE = "La clave lleva al menos 8 caracteres y hasta 72 bytes";

    private static final Pattern NOMBRE = Pattern.compile("[a-z0-9._-]{3,30}");
    private static final int MINIMO = 8;
    private static final int MAXIMO_BYTES = 72;  // BCrypt no mira mas alla
    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder();
    /** Se compara con este si el usuario no existe, para tardar lo mismo y no revelarlo. */
    private static final String DE_NADIE = BCRYPT.encode("nadie-usa-esta-clave");

    private Claves() {
    }

    static String normalizar(String nombre) {
        return nombre == null ? "" : nombre.trim().toLowerCase(Locale.ROOT);
    }

    static boolean nombreValido(String nombre) {
        return NOMBRE.matcher(nombre).matches();
    }

    static boolean claveValida(String clave) {
        return clave != null && clave.length() >= MINIMO
                && clave.getBytes(StandardCharsets.UTF_8).length <= MAXIMO_BYTES;
    }

    static String cifrar(String clave) {
        return BCRYPT.encode(clave);
    }

    /** hash es null si el usuario no existe. */
    static boolean coincide(String clave, String hash) {
        boolean igual = BCRYPT.matches(clave, hash == null ? DE_NADIE : hash);
        return igual && hash != null;
    }
}
