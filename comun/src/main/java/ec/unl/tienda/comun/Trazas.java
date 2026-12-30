package ec.unl.tienda.comun;

import java.util.Map;

/**
 * Eventos y detalle de cada TRAZA (constitucion, seccion 5.5). Las mediciones leen estos campos,
 * asi que son obligatorios. Los nodos van como numero: 2 es {@code pedidos-2} o {@code validacion-2}.
 *
 * <p>Uso: {@code bus.traza(Trazas.SALE_SC, null, new Trazas.SaleSc(recurso, tsSolicitud))}
 */
public final class Trazas {

    public static final String ESTADO_PEDIDO = "ESTADO_PEDIDO";
    public static final String PIDE_SC = "PIDE_SC";
    public static final String ENTRA_SC = "ENTRA_SC";
    public static final String SALE_SC = "SALE_SC";
    public static final String NODO_CAIDO = "NODO_CAIDO";
    public static final String NODO_VUELVE = "NODO_VUELVE";
    public static final String COORDINADOR = "COORDINADOR";
    public static final String VOTO = "VOTO";
    public static final String DECISION = "DECISION";
    public static final String MENSAJE_PERDIDO = "MENSAJE_PERDIDO";

    /** totalMs cuenta desde que se recibio el pedido; retomado indica que lo continua otro nodo. */
    public record EstadoPedido(String estado, int nodo, long totalMs, boolean retomado) {
    }

    public record PideSc(String recurso, long tsSolicitud) {
    }

    public record EntraSc(String recurso, long tsSolicitud, long esperaMs) {
    }

    /** Se publica antes de responder a los diferidos. */
    public record SaleSc(String recurso, long tsSolicitud) {
    }

    /** Detalle de NODO_CAIDO y de NODO_VUELVE. */
    public record Nodo(int nodo) {
    }

    public record Coordinador(int coordinador, long eleccionMs) {
    }

    public record Voto(int general, String valor, int ronda, boolean traidor) {
    }

    /** votos: valor acordado para cada general, por ejemplo {"1":"APROBAR"}. */
    public record Decision(String decision, Map<String, String> votos, long duracionMs) {
    }

    public record MensajePerdido(String tipo, String destino) {
    }

    private Trazas() {
    }
}
