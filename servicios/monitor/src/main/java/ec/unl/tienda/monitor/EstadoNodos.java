package ec.unl.tienda.monitor;

import com.fasterxml.jackson.databind.JsonNode;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class EstadoNodos {

    public record Nodo(
        String proceso,
        String estado,
        Integer coordinador,
        long reloj
    ) {}

    private final Map<String, Nodo> nodos =
        new LinkedHashMap<>();

    public EstadoNodos() {
        for (int i = 1; i <= 4; i++) {
            inicializar("pedidos-" + i);
        }

        for (int i = 1; i <= 4; i++) {
            inicializar("validacion-" + i);
        }

        inicializar("inventario");
        inicializar("pagos");
    }

    private void inicializar(String proceso) {
        nodos.put(
            proceso,
            new Nodo(proceso, "desconocido", null, 0)
        );
    }

    public synchronized List<Nodo> listar() {
        return List.copyOf(nodos.values());
    }

    public synchronized void observar(MensajeObservado mensaje) {
        Nodo anterior = nodos.get(mensaje.origen());

        if (anterior == null) {
            return;
        }

        String estado = "caido".equals(anterior.estado())
                && !Tipos.LATIDO.equals(mensaje.tipo())
                ? "caido"
                : "vivo";

        Integer coordinador = anterior.coordinador();

        if (Tipos.LATIDO.equals(mensaje.tipo())
                && mensaje.datos() != null) {

            JsonNode valor =
                mensaje.datos().path("coordinador");

            if (valor.isIntegralNumber()) {
                coordinador = valor.asInt();
            } else if (valor.isNull()) {
                coordinador = null;
            }
        }

        if (Tipos.BULLY_COORDINATOR.equals(mensaje.tipo())
                && mensaje.origen().startsWith("pedidos-")) {

            coordinador = Integer.parseInt(
                mensaje.origen().substring("pedidos-".length())
            );
        }

        nodos.put(
            mensaje.origen(),
            new Nodo(
                mensaje.origen(),
                estado,
                coordinador,
                Math.max(anterior.reloj(), mensaje.lamport())
            )
        );

        if (Tipos.TRAZA.equals(mensaje.tipo())) {
            procesarTraza(mensaje);
        }
    }

    private void procesarTraza(MensajeObservado mensaje) {
        if (mensaje.datos() == null
                || !mensaje.origen().startsWith("pedidos-")) {
            return;
        }

        String evento =
            mensaje.datos().path("evento").asText();

        JsonNode detalle =
            mensaje.datos().path("detalle");

        switch (evento) {
            case Trazas.NODO_CAIDO ->
                cambiarEstado(detalle, "caido");

            case Trazas.NODO_VUELVE ->
                cambiarEstado(detalle, "vivo");

            case Trazas.COORDINADOR -> {
                JsonNode valor = detalle.path("coordinador");

                if (valor.isIntegralNumber()) {
                    Nodo nodo = nodos.get(mensaje.origen());

                    nodos.put(
                        nodo.proceso(),
                        new Nodo(
                            nodo.proceso(),
                            nodo.estado(),
                            valor.asInt(),
                            nodo.reloj()
                        )
                    );
                }
            }

            default -> {
                // Las demas trazas no cambian el estado.
            }
        }
    }

    private void cambiarEstado(
            JsonNode detalle, String estado) {

        JsonNode valor = detalle.path("nodo");

        if (!valor.isIntegralNumber()) {
            return;
        }

        String proceso = "pedidos-" + valor.asInt();
        Nodo nodo = nodos.get(proceso);

        if (nodo != null) {
            nodos.put(
                proceso,
                new Nodo(
                    proceso,
                    estado,
                    nodo.coordinador(),
                    nodo.reloj()
                )
            );
        }
    }
}
