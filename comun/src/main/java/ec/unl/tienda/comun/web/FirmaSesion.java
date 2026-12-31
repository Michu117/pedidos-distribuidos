package ec.unl.tienda.comun.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Crea y comprueba la sesion: un JWT firmado con HMAC-SHA256. Todos los servicios tienen la misma
 * SESION_CLAVE y la comprueban solos, asi que quien ya entro sigue comprando aunque caiga usuarios.
 */
public class FirmaSesion {

    public static final Duration DURACION = Duration.ofHours(2);
    private static final int CLAVE_MINIMA = 32;

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Base64.Encoder A_TEXTO = Base64.getUrlEncoder().withoutPadding();
    /** Fija: un token que pida otro algoritmo, como "none", no coincide y se rechaza. */
    private static final String CABECERA = A_TEXTO.encodeToString(
            "{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));

    private final SecretKeySpec clave;

    public FirmaSesion(String clave) {
        if (clave == null || clave.getBytes(StandardCharsets.UTF_8).length < CLAVE_MINIMA) {
            throw new IllegalArgumentException("SESION_CLAVE debe tener al menos " + CLAVE_MINIMA + " caracteres");
        }
        this.clave = new SecretKeySpec(clave.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public String crear(Usuario usuario, Instant ahora) {
        String datos = JSON.createObjectNode().put("sub", usuario.nombre()).put("rol", usuario.rol())
                .put("exp", ahora.plus(DURACION).getEpochSecond()).toString();
        String firmado = CABECERA + "." + A_TEXTO.encodeToString(datos.getBytes(StandardCharsets.UTF_8));
        return firmado + "." + A_TEXTO.encodeToString(firma(firmado));
    }

    /** Vacio si la firma no es correcta o la sesion ya vencio. */
    public Optional<Usuario> leer(String token, Instant ahora) {
        String[] partes = token == null ? new String[0] : token.split("\\.", -1);
        if (partes.length != 3 || !partes[0].equals(CABECERA)) {
            return Optional.empty();
        }
        try {
            byte[] enviada = Base64.getUrlDecoder().decode(partes[2]);
            if (!MessageDigest.isEqual(firma(partes[0] + "." + partes[1]), enviada)) {
                return Optional.empty();
            }
            JsonNode datos = JSON.readTree(Base64.getUrlDecoder().decode(partes[1]));
            return ahora.getEpochSecond() < datos.path("exp").asLong()
                    ? Optional.of(new Usuario(datos.path("sub").asText(), datos.path("rol").asText()))
                    : Optional.empty();
        } catch (IllegalArgumentException | IOException e) {
            return Optional.empty();
        }
    }

    private byte[] firma(String texto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");  // no se puede compartir entre hilos
            mac.init(clave);
            return mac.doFinal(texto.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
