package ec.unl.tienda.monitor;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

@Component
public class RegistroMensajes {

    public static final int LIMITE = 50_000;

    private final Deque<MensajeObservado> mensajes =
        new ArrayDeque<>(LIMITE);

    /**
     * Guarda el mensaje y elimina el mas antiguo
     * cuando se alcanza la capacidad maxima.
     */
    public synchronized void registrar(
            MensajeObservado mensaje) {

        if (mensajes.size() >= LIMITE) {
            mensajes.removeFirst();
        }

        mensajes.addLast(mensaje);
    }

    /**
     * Devuelve una copia en orden de llegada.
     */
    public synchronized List<MensajeObservado> listar() {
        return List.copyOf(mensajes);
    }

    public synchronized int cantidad() {
        return mensajes.size();
    }

    /**
     * Filtra por hora de recepcion y correlacion.
     * Los limites temporales son inclusivos.
     */
    public synchronized List<MensajeObservado> filtrar(
            Instant desde,
            Instant hasta,
            String correlacion) {

        return mensajes.stream()
            .filter(m -> desde == null
                || !m.recibidoEn().isBefore(desde))
            .filter(m -> hasta == null
                || !m.recibidoEn().isAfter(hasta))
            .filter(m -> correlacion == null
                || correlacion.isBlank()
                || correlacion.equals(m.correlacion()))
            .toList();
    }
}
