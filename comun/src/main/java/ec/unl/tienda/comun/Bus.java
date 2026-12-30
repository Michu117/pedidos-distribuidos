package ec.unl.tienda.comun;

import java.util.function.Consumer;

/**
 * Unica via para enviar y recibir mensajes. Pone la marca de Lamport al enviar y al recibir.
 *
 * <p>Las acciones de {@link #escuchar} deben terminar rapido: corren en el hilo que entrega los
 * mensajes. Nunca esperan ahi una respuesta ni llaman a {@code ExclusionMutua.entrar()}.
 */
public interface Bus {

    /** Comandos y respuestas de la compra. */
    void enviarNegocio(String destino, String tipo, String correlacion, Object datos);

    /**
     * Mensajes de los algoritmos, uno por destinatario. El destino {@code pedidos-todos} es solo
     * para LATIDO y tambien le llega a quien lo envia. Los tipos {@code CTRL_*} salen por el
     * exchange de control con marca 0.
     */
    void enviarNodo(String destino, String tipo, String correlacion, Object datos);

    /** Publica una TRAZA para el monitor. Los campos de cada detalle estan en {@link Trazas}. */
    void traza(String evento, String correlacion, Object detalle);

    /** Registra una accion para un tipo de mensaje. Se llama en el constructor, antes de arrancar. */
    void escuchar(String tipo, Consumer<Mensaje> accion);
}
