package ec.unl.tienda.comun;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/**
 * Sobre comun de todos los mensajes (constitucion, seccion 5.1).
 * {@code fechaHora} solo sirve para mostrar y medir: ninguna decision depende de ella.
 */
public record Mensaje(UUID id, String tipo, int version, String origen, String destino,
                      long lamport, Instant fechaHora, String correlacion, JsonNode datos) {
}
