package ec.unl.tienda.eleccion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * E3: detector de caidas por latidos (constitucion, seccion 7.3).
 *
 * <p>Envia {@code LATIDO} cada 1 s. Un nodo que calla 4 s se da por caido, y vuelve con su siguiente
 * latido. Al arrancar se supone que todos estan vivos: el que no lo este se descubre en 4 s, que es
 * lo que dura el ingreso.
 */
public class DetectorLatidos implements DetectorCaidas, AutoCloseable {

    /** Tiempos del detector. Los de la constitucion son 1 s, 4 s y 4 s. */
    public record Tiempos(Duration latido, Duration caida, Duration ingreso) {
        public static final Tiempos NORMALES =
                new Tiempos(Duration.ofSeconds(1), Duration.ofSeconds(4), Duration.ofSeconds(4));
    }

    private static final Logger log = LoggerFactory.getLogger(DetectorLatidos.class);

    private final Bus bus;
    private final int yo;
    private final Tiempos tiempos;
    private final long arranque = System.nanoTime();
    /** Ultimo latido de cada uno de los otros nodos, en System.nanoTime(). Lo protege synchronized. */
    private final Map<Integer, Long> ultimoLatido = new HashMap<>();
    private final Set<Integer> caidos = new HashSet<>();
    private final List<IntConsumer> alCaer = new CopyOnWriteArrayList<>();
    private final List<IntConsumer> alVolver = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService temporizador;
    /** A quien reconoce este nodo como coordinador. Lo pone Bully y viaja en cada latido. */
    private volatile Supplier<OptionalInt> coordinador = OptionalInt::empty;

    public DetectorLatidos(Bus bus, int yo, List<Integer> nodos) {
        this(bus, yo, nodos, Tiempos.NORMALES);
    }

    public DetectorLatidos(Bus bus, int yo, List<Integer> nodos, Tiempos tiempos) {
        this.bus = bus;
        this.yo = yo;
        this.tiempos = tiempos;
        for (int n : nodos) {
            if (n != yo) {
                ultimoLatido.put(n, arranque);
            }
        }
        bus.escuchar(Tipos.LATIDO, this::alRecibirLatido);
        temporizador = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("latidos-" + yo).factory());
        long periodo = tiempos.latido().toMillis();
        temporizador.scheduleAtFixedRate(this::enviarLatido, 0, periodo, TimeUnit.MILLISECONDS);
        // Se revisa mas seguido que el latido para no sumar hasta 1 s al tiempo de deteccion
        long revision = Math.max(1, periodo / 4);
        temporizador.scheduleAtFixedRate(this::revisarCaidas, revision, revision, TimeUnit.MILLISECONDS);
    }

    void anunciar(Supplier<OptionalInt> coordinador) {
        this.coordinador = coordinador;
    }

    /** Un fallo de RabbitMQ no puede detener el temporizador: el siguiente latido lo reintenta. */
    private void enviarLatido() {
        try {
            OptionalInt actual = coordinador.get();
            Integer valor = actual.isPresent() ? actual.getAsInt() : null;
            bus.enviarNodo("pedidos-todos", Tipos.LATIDO, null, Collections.singletonMap("coordinador", valor));
        } catch (RuntimeException e) {
            log.warn("No salio el latido: {}", e.toString());
        }
    }

    private void alRecibirLatido(Mensaje m) {
        int origen = Nodos.numero(m.origen());
        boolean volvio;
        synchronized (this) {
            if (!ultimoLatido.containsKey(origen)) {
                return; // el propio, que tambien llega por pedidos.todos
            }
            ultimoLatido.put(origen, System.nanoTime());
            volvio = caidos.remove(origen);
        }
        if (volvio) {
            avisar(alVolver, origen, Trazas.NODO_VUELVE);
        }
    }

    private void revisarCaidas() {
        List<Integer> nuevos = new ArrayList<>();
        synchronized (this) {
            long ahora = System.nanoTime();
            ultimoLatido.forEach((nodo, visto) -> {
                if (ahora - visto > tiempos.caida().toNanos() && caidos.add(nodo)) {
                    nuevos.add(nodo);
                }
            });
        }
        nuevos.forEach(nodo -> avisar(alCaer, nodo, Trazas.NODO_CAIDO));
    }

    private void avisar(List<IntConsumer> acciones, int nodo, String evento) {
        log.info("{}: pedidos-{}", evento, nodo);
        List<Runnable> pasos = new ArrayList<>();
        pasos.add(() -> bus.traza(evento, null, new Trazas.Nodo(nodo)));
        acciones.forEach(a -> pasos.add(() -> a.accept(nodo)));
        for (Runnable paso : pasos) {
            try {
                paso.run();
            } catch (RuntimeException e) {
                log.warn("Fallo al avisar {} de pedidos-{}: {}", evento, nodo, e.toString());
            }
        }
    }

    @Override
    public synchronized Set<Integer> vivos() {
        Set<Integer> vivos = new HashSet<>(ultimoLatido.keySet());
        vivos.removeAll(caidos);
        return vivos;
    }

    @Override
    public void alCaer(IntConsumer accion) {
        alCaer.add(accion);
    }

    @Override
    public void alVolver(IntConsumer accion) {
        alVolver.add(accion);
    }

    @Override
    public boolean ingresoTerminado() {
        return System.nanoTime() - arranque >= tiempos.ingreso().toNanos();
    }

    @Override
    public void close() {
        temporizador.shutdownNow();
    }
}
