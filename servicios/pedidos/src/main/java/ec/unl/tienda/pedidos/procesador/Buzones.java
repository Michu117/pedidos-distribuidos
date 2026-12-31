package ec.unl.tienda.pedidos.procesador;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Un buzon por cada pedido que atiende este nodo. El hilo que lee RabbitMQ solo deja ahi la
 * respuesta; el hilo del pedido la recoge. Asi no se pierde ninguna, aunque lleguen varias juntas o
 * antes de que el pedido empiece a esperar.
 */
class Buzones {

    private static final List<String> RESPUESTAS = List.of(Tipos.INVENTARIO_STOCK, Tipos.INVENTARIO_RESERVADO,
            Tipos.INVENTARIO_LIBERADO, Tipos.INVENTARIO_CONFIRMADO, Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO,
            Tipos.PAGO_REEMBOLSADO, Tipos.VALIDACION_DECIDIDA);

    private final Map<String, BlockingQueue<Mensaje>> abiertos = new ConcurrentHashMap<>();

    Buzones(Bus bus) {
        RESPUESTAS.forEach(tipo -> bus.escuchar(tipo, this::dejar));
    }

    private void dejar(Mensaje m) {
        BlockingQueue<Mensaje> buzon = m.correlacion() == null ? null : abiertos.get(m.correlacion());
        if (buzon != null) {
            buzon.add(m);
        }
    }

    /** Null si este nodo ya esta atendiendo el pedido. */
    BlockingQueue<Mensaje> abrir(UUID pedido) {
        BlockingQueue<Mensaje> nuevo = new LinkedBlockingQueue<>();
        return abiertos.putIfAbsent(pedido.toString(), nuevo) == null ? nuevo : null;
    }

    void cerrar(UUID pedido) {
        abiertos.remove(pedido.toString());
    }

    boolean abierto(UUID pedido) {
        return abiertos.containsKey(pedido.toString());
    }
}
