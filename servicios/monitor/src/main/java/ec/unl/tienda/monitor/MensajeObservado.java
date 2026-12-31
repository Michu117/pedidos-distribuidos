package ec.unl.tienda.monitor;

import com.fasterxml.jackson.databind.JsonNode;
import ec.unl.tienda.comun.Mensaje;

import java.time.Instant;
import java.util.UUID;

/**
 * Copia de un mensaje distribuido con la hora
 * en que fue recibido por el Monitor.
 */
public record MensajeObservado(
    UUID id,
    String tipo,
    int version,
    String origen,
    String destino,
    long lamport,
    Instant fechaHora,
    String correlacion,
    JsonNode datos,
    Instant recibidoEn
) {

    public static MensajeObservado desde(
            Mensaje mensaje, Instant recibidoEn) {

        return new MensajeObservado(
            mensaje.id(),
            mensaje.tipo(),
            mensaje.version(),
            mensaje.origen(),
            mensaje.destino(),
            mensaje.lamport(),
            mensaje.fechaHora(),
            mensaje.correlacion(),
            mensaje.datos() == null
                ? null
                : mensaje.datos().deepCopy(),
            recibidoEn
        );
    }
}
