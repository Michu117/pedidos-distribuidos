package ec.unl.tienda.comun.bus;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.RelojLamport;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Bus para pruebas: conecta varios nodos en un mismo programa, sin RabbitMQ.
 *
 * <pre>{@code
 * try (var red = new BusEnMemoria.Red()) {
 *     RelojDePrueba reloj = new RelojDePrueba();
 *     BusEnMemoria uno = red.nodo("pedidos-1", reloj);
 *     BusEnMemoria dos = red.nodo("pedidos-2", reloj);
 *     uno.fallos().configurar(0.2, 0);   // pierde 20 % de lo que envia pedidos-1
 *     red.caer("pedidos-2");             // docker kill
 *     red.reiniciar("pedidos-2", reloj, bus -> new MiAlgoritmo(bus));   // docker start
 * }
 * }</pre>
 *
 * Igual que en RabbitMQ, cada nodo tiene un hilo para su cola .nodo y otro para su cola .negocio.
 * Al caer se borra la cola .nodo y se conserva la .negocio.
 */
public final class BusEnMemoria extends BusBase implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BusEnMemoria.class);

    private final Red red;
    private final BlockingDeque<byte[]> colaNodo = new LinkedBlockingDeque<>();
    private final BlockingDeque<byte[]> colaNegocio;
    private volatile boolean caido;
    private volatile boolean cerrado;

    private BusEnMemoria(Red red, String proceso, RelojLamport reloj, FallosDeRed fallos,
                         BlockingDeque<byte[]> colaNegocio) {
        super(proceso, reloj, fallos);
        this.red = red;
        this.colaNegocio = colaNegocio;
    }

    private void arrancar() {
        Thread.ofPlatform().daemon().name(proceso() + ".nodo").start(() -> atender(colaNodo));
        Thread.ofPlatform().daemon().name(proceso() + ".negocio").start(() -> atender(colaNegocio));
    }

    @Override
    protected void transmitir(Exchange exchange, Mensaje mensaje) {
        if (!caido && !cerrado) {
            red.repartir(exchange, mensaje);
        }
    }

    private void atender(BlockingDeque<byte[]> cola) {
        try {
            while (!cerrado) {
                if (caido) {
                    Thread.sleep(5);
                    continue;
                }
                byte[] json = cola.poll(20, TimeUnit.MILLISECONDS);
                if (json == null) {
                    continue;
                }
                if (caido || cerrado) {
                    // Cayo mientras lo sacaba: el mensaje de negocio vuelve a su cola
                    if (cola == colaNegocio) {
                        cola.addFirst(json);
                    }
                    continue;
                }
                try {
                    recibir(MensajeJson.leer(json));
                } catch (RuntimeException e) {
                    log.error("{}: fallo una accion", proceso(), e);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        cerrado = true;
        cerrarRetrasados();
    }

    /** La red que une los nodos de una prueba. */
    public static final class Red implements AutoCloseable {

        private final Map<String, BusEnMemoria> nodos = new ConcurrentHashMap<>();
        private final Map<String, BlockingDeque<byte[]>> colasNegocio = new ConcurrentHashMap<>();
        private final List<Mensaje> mensajes = Collections.synchronizedList(new ArrayList<>());

        /** Conecta un proceso nuevo, que empieza a leer sus colas enseguida. */
        public BusEnMemoria nodo(String proceso, RelojLamport reloj) {
            return nodo(proceso, reloj, new FallosDeRed());
        }

        public BusEnMemoria nodo(String proceso, RelojLamport reloj, FallosDeRed fallos) {
            if (nodos.containsKey(proceso)) {
                throw new IllegalArgumentException("Ya existe " + proceso + ": usa reiniciar()");
            }
            return conectar(proceso, reloj, fallos, bus -> { });
        }

        /**
         * Reemplaza un proceso por otro sin memoria, que hereda la cola .negocio. Las acciones se
         * registran en {@code armar}: el nodo lee sus colas cuando termina, y asi no se pierde nada.
         */
        public BusEnMemoria reiniciar(String proceso, RelojLamport reloj, Consumer<BusEnMemoria> armar) {
            existente(proceso).close();
            return conectar(proceso, reloj, new FallosDeRed(), armar);
        }

        private BusEnMemoria conectar(String proceso, RelojLamport reloj, FallosDeRed fallos,
                                      Consumer<BusEnMemoria> armar) {
            BusEnMemoria bus = new BusEnMemoria(this, proceso, reloj, fallos,
                    colasNegocio.computeIfAbsent(proceso, p -> new LinkedBlockingDeque<>()));
            armar.accept(bus);
            nodos.put(proceso, bus);
            bus.arrancar();
            return bus;
        }

        /** El nodo deja de enviar y de recibir. */
        public void caer(String proceso) {
            BusEnMemoria nodo = existente(proceso);
            nodo.caido = true;
            nodo.colaNodo.clear();
        }

        /** El mismo proceso vuelve a conectarse, con su memoria. Ver tambien reiniciar(). */
        public void volver(String proceso) {
            BusEnMemoria nodo = existente(proceso);
            nodo.colaNodo.clear();
            nodo.caido = false;
        }

        /** Lo que veria el monitor: negocio, nodos y trazas en orden, sin los mensajes perdidos. */
        public List<Mensaje> mensajes() {
            synchronized (mensajes) {
                return List.copyOf(mensajes);
            }
        }

        public List<Mensaje> mensajes(String tipo) {
            return mensajes().stream().filter(m -> m.tipo().equals(tipo)).toList();
        }

        /** Trazas de un evento, por ejemplo ENTRA_SC. */
        public List<Mensaje> trazas(String evento) {
            return mensajes("TRAZA").stream()
                    .filter(m -> m.datos().path("evento").asText().equals(evento)).toList();
        }

        private BusEnMemoria existente(String proceso) {
            BusEnMemoria nodo = nodos.get(proceso);
            if (nodo == null) {
                throw new IllegalArgumentException("No existe el nodo " + proceso);
            }
            return nodo;
        }

        private void repartir(Exchange exchange, Mensaje mensaje) {
            byte[] json = MensajeJson.escribir(mensaje);
            if (exchange != Exchange.CONTROL) {
                mensajes.add(mensaje);
            }
            switch (exchange) {
                case NEGOCIO -> colasNegocio
                        .computeIfAbsent(mensaje.destino(), p -> new LinkedBlockingDeque<>()).add(json);
                case NODOS, CONTROL -> nodos.values().stream()
                        .filter(n -> n.proceso().equals(mensaje.destino())
                                || mensaje.destino().equals("pedidos-todos") && n.proceso().startsWith("pedidos-"))
                        .filter(n -> !n.caido)
                        .forEach(n -> n.colaNodo.add(json));
                case TRAZAS -> { }
            }
        }

        @Override
        public void close() {
            nodos.values().forEach(BusEnMemoria::close);
        }
    }
}
