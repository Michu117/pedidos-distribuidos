package ec.unl.tienda.comun.bus;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import ec.unl.tienda.comun.Mensaje;
import java.io.IOException;

/**
 * Pasa los mensajes a JSON y de vuelta. No usa el ObjectMapper de Spring para que ningun servicio
 * cambie el formato por accidente. El dinero se lee como BigDecimal y conserva sus decimales.
 */
public final class MensajeJson {

    private static final ObjectMapper JSON = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();

    private MensajeJson() {
    }

    /** Convierte los datos de un mensaje. Sin datos queda un objeto vacio. */
    public static JsonNode arbol(Object datos) {
        return datos == null ? JSON.createObjectNode() : JSON.valueToTree(datos);
    }

    public static byte[] escribir(Mensaje mensaje) {
        try {
            return JSON.writeValueAsBytes(mensaje);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("No se pudo convertir el mensaje " + mensaje.tipo(), e);
        }
    }

    /** @throws IllegalArgumentException si no es un mensaje con id, tipo y origen */
    public static Mensaje leer(byte[] json) {
        Mensaje mensaje;
        try {
            mensaje = JSON.readValue(json, Mensaje.class);
        } catch (IOException e) {
            throw new IllegalArgumentException("El mensaje no es JSON valido", e);
        }
        if (mensaje == null || mensaje.id() == null || mensaje.tipo() == null || mensaje.origen() == null) {
            throw new IllegalArgumentException("Al mensaje le falta id, tipo u origen");
        }
        return mensaje;
    }
}
