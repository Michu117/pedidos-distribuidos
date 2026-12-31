package ec.unl.tienda.eleccion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Eleccion;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * E3: eleccion Bully entre los nodos de Pedidos (constitucion, seccion 7.3). Gana el id mayor.
 *
 * <pre>
 * sin coordinador, coordinador caido o con id menor que el mio
 *   -> BULLY_ELECTION a los de id mayor                        (ESPERA_OK, 2 s)
 *        nadie contesta  -> soy coordinador, BULLY_COORDINATOR a todos
 *        llega BULLY_OK  -> otro mayor se encarga              (ESPERA_COORDINADOR, 4 s)
 *             llega BULLY_COORDINATOR -> termino
 *             no llega                -> se empieza otra vez
 * </pre>
 *
 * El estado se protege con synchronized: lo tocan el hilo de la cola .nodo, el detector y el
 * temporizador.
 */
public class Bully implements Eleccion, AutoCloseable {

    /** Esperas de la eleccion. Las de la constitucion son 2 s y 4 s. */
    public record Tiempos(Duration ok, Duration coordinador) {
        public static final Tiempos NORMALES = new Tiempos(Duration.ofSeconds(2), Duration.ofSeconds(4));
    }

    private enum Fase { SIN_ELECCION, ESPERA_OK, ESPERA_COORDINADOR }

    private static final Logger log = LoggerFactory.getLogger(Bully.class);
    private static final long REVISION_MS = 200;

    private final Bus bus;
    private final int yo;
    private final List<Integer> otros;
    private final DetectorCaidas detector;
    private final Tiempos tiempos;
    private final List<IntConsumer> alCambiar = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService temporizador;

    private Fase fase = Fase.SIN_ELECCION;
    /** Cuando empezo la fase actual y cuando empezo toda la eleccion. */
    private long inicioFase;
    private long inicioEleccion;
    private volatile OptionalInt coordinador = OptionalInt.empty();

    public Bully(Bus bus, int yo, List<Integer> nodos, DetectorCaidas detector) {
        this(bus, yo, nodos, detector, Tiempos.NORMALES);
    }

    public Bully(Bus bus, int yo, List<Integer> nodos, DetectorCaidas detector, Tiempos tiempos) {
        this.bus = bus;
        this.yo = yo;
        this.otros = nodos.stream().filter(n -> n != yo).sorted().toList();
        this.detector = detector;
        this.tiempos = tiempos;
        bus.escuchar(Tipos.BULLY_ELECTION, this::alPedirEleccion);
        bus.escuchar(Tipos.BULLY_OK, this::alRecibirOk);
        bus.escuchar(Tipos.BULLY_COORDINATOR, m -> alAnunciarse(Nodos.numero(m.origen())));
        bus.escuchar(Tipos.LATIDO, this::alRecibirLatido);
        detector.alCaer(this::alCaer);
        temporizador = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("bully-" + yo).factory());
        temporizador.scheduleWithFixedDelay(this::revisar, REVISION_MS, REVISION_MS, TimeUnit.MILLISECONDS);
    }

    // ---------------------------------------------------------------- Lo que llega

    /** Alguien de id menor busca coordinador: le contesto que sigo vivo y me encargo yo. */
    private synchronized void alPedirEleccion(Mensaje m) {
        int origen = Nodos.numero(m.origen());
        if (origen == 0 || origen >= yo || !detector.ingresoTerminado()) {
            return;
        }
        enviar(origen, Tipos.BULLY_OK);
        if (fase == Fase.SIN_ELECCION) {
            empezar();
        }
    }

    private synchronized void alRecibirOk(Mensaje m) {
        if (fase == Fase.ESPERA_OK && Nodos.numero(m.origen()) > yo) {
            pasarA(Fase.ESPERA_COORDINADOR);
        }
    }

    /** BULLY_COORDINATOR, o un latido que vale lo mismo. */
    private synchronized void alAnunciarse(int nuevo) {
        if (nuevo > yo) {
            reconocer(nuevo);
        } else if (nuevo != 0 && nuevo != yo && detector.ingresoTerminado() && fase == Fase.SIN_ELECCION) {
            empezar(); // se anuncio alguien menor que yo
        }
    }

    /** Corrige un BULLY_COORDINATOR perdido: el coordinador repite en cada latido que lo es. */
    private synchronized void alRecibirLatido(Mensaje m) {
        int origen = Nodos.numero(m.origen());
        boolean seDeclara = m.datos().path("coordinador").asInt(0) == origen;
        if (seDeclara && origen > yo && (coordinador.isEmpty() || origen > coordinador.getAsInt())) {
            reconocer(origen);
        }
    }

    private synchronized void alCaer(int nodo) {
        if (coordinador.isPresent() && coordinador.getAsInt() == nodo) {
            coordinador = OptionalInt.empty();
            revisar();
        }
    }

    // ---------------------------------------------------------------- La eleccion

    /** Decide si hace falta una eleccion y vigila los plazos de la que este en curso. */
    private synchronized void revisar() {
        try {
            switch (fase) {
                case SIN_ELECCION -> {
                    if (detector.ingresoTerminado() && (coordinador.isEmpty() || coordinador.getAsInt() < yo)) {
                        empezar();
                    }
                }
                case ESPERA_OK -> {
                    if (vencio(tiempos.ok())) {
                        declararme();
                    }
                }
                case ESPERA_COORDINADOR -> {
                    if (vencio(tiempos.coordinador())) {
                        preguntarALosMayores();
                    }
                }
            }
        } catch (RuntimeException e) {
            log.warn("Fallo al revisar la eleccion: {}", e.toString());
        }
    }

    private void empezar() {
        inicioEleccion = System.nanoTime();
        preguntarALosMayores();
    }

    /** Se pregunta a todos los mayores, tambien a los que parecen caidos: contestan solo los vivos. */
    private void preguntarALosMayores() {
        List<Integer> mayores = otros.stream().filter(n -> n > yo).toList();
        if (mayores.isEmpty()) {
            declararme();
            return;
        }
        pasarA(Fase.ESPERA_OK);
        mayores.forEach(n -> enviar(n, Tipos.BULLY_ELECTION));
    }

    private void declararme() {
        reconocer(yo);
        otros.forEach(n -> enviar(n, Tipos.BULLY_COORDINATOR));
    }

    private void reconocer(int nuevo) {
        long eleccionMs = fase == Fase.SIN_ELECCION && nuevo != yo ? 0
                : Duration.ofNanos(System.nanoTime() - inicioEleccion).toMillis();
        fase = Fase.SIN_ELECCION;
        boolean cambio = coordinador.isEmpty() || coordinador.getAsInt() != nuevo;
        coordinador = OptionalInt.of(nuevo);
        if (!cambio) {
            return;
        }
        log.info("Coordinador: pedidos-{}", nuevo);
        try {
            bus.traza(Trazas.COORDINADOR, null, new Trazas.Coordinador(nuevo, eleccionMs));
        } catch (RuntimeException e) {
            log.warn("No salio la traza COORDINADOR: {}", e.toString());
        }
        alCambiar.forEach(a -> a.accept(nuevo));
    }

    private void pasarA(Fase nueva) {
        fase = nueva;
        inicioFase = System.nanoTime();
    }

    private boolean vencio(Duration plazo) {
        return System.nanoTime() - inicioFase >= plazo.toNanos();
    }

    /** Un envio que falla cuenta como mensaje perdido: los plazos y los latidos lo corrigen. */
    private void enviar(int nodo, String tipo) {
        try {
            bus.enviarNodo(Nodos.nombre(nodo), tipo, null, null);
        } catch (RuntimeException e) {
            log.warn("No salio {} a pedidos-{}: {}", tipo, nodo, e.toString());
        }
    }

    @Override
    public OptionalInt coordinador() {
        return coordinador;
    }

    @Override
    public boolean soyCoordinador() {
        OptionalInt actual = coordinador;
        return actual.isPresent() && actual.getAsInt() == yo;
    }

    @Override
    public void alCambiar(IntConsumer accion) {
        alCambiar.add(accion);
    }

    @Override
    public void close() {
        temporizador.shutdownNow();
    }
}
