package ec.unl.tienda.exclusion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.ExclusionMutua;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Ricart-Agrawala por recurso. Cada recurso tiene su estado RELEASED, WANTED o HELD.
 */
public class RicartAgrawala implements ExclusionMutua, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RicartAgrawala.class);

    private enum Estado { RELEASED, WANTED, HELD }

    private static final class Recurso {
        final String nombre;
        final ReentrantLock turno = new ReentrantLock(true);
        Estado estado = Estado.RELEASED;
        long tsSolicitud;
        final Set<Integer> pendientes = new TreeSet<>();
        final Map<Integer, Long> diferidos = new HashMap<>();

        Recurso(String nombre) {
            this.nombre = nombre;
        }
    }

    private final Bus bus;
    private final RelojLamport reloj;
    private final DetectorCaidas detector;
    private final int yo;
    private final Map<String, Recurso> recursos = new ConcurrentHashMap<>();
    private final ReentrantLock candado = new ReentrantLock();
    private final Condition cambio = candado.newCondition();
    private final ScheduledExecutorService reenvios;

    public RicartAgrawala(Bus bus, RelojLamport reloj, DetectorCaidas detector, int yo) {
        this(bus, reloj, detector, yo, 1000);
    }

    public RicartAgrawala(Bus bus, RelojLamport reloj, DetectorCaidas detector, int yo, long reenvioMs) {
        this.bus = bus;
        this.reloj = reloj;
        this.detector = detector;
        this.yo = yo;
        bus.escuchar(Tipos.RA_REQUEST, this::alRecibirSolicitud);
        bus.escuchar(Tipos.RA_REPLY, this::alRecibirRespuesta);
        detector.alCaer(this::alCaer);
        detector.alVolver(this::alVolver);
        reenvios = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("ra-reenvio").factory());
        reenvios.scheduleAtFixedRate(this::reenviarSolicitudes, reenvioMs, reenvioMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public void entrar(String nombre, Duration limite) throws TimeoutException {
        long inicio = System.nanoTime();
        long fin = inicio + limite.toNanos();
        Recurso r = recursos.computeIfAbsent(nombre, Recurso::new);
        if (!adquirirTurno(r, fin)) {
            throw new TimeoutException("Sin turno local para " + nombre);
        }
        boolean entro = false;
        long ts = -1;
        try {
            esperarIngreso(fin);
            List<Integer> destinos;
            candado.lock();
            try {
                r.estado = Estado.WANTED;
                r.tsSolicitud = reloj.evento();
                ts = r.tsSolicitud;
                r.pendientes.clear();
                r.pendientes.addAll(detector.vivos());
                destinos = List.copyOf(r.pendientes);
                if (destinos.isEmpty()) {
                    r.estado = Estado.HELD; // no queda nadie a quien pedir permiso
                }
            } finally {
                candado.unlock();
            }
            bus.traza(Trazas.PIDE_SC, null, new Trazas.PideSc(nombre, ts));
            enviarSolicitud(destinos, nombre, ts);

            candado.lock();
            try {
                while (r.estado == Estado.WANTED) {
                    long restante = fin - System.nanoTime();
                    if (restante <= 0) {
                        liberarEspera(r, ts);
                        throw new TimeoutException("Sin permiso para " + nombre);
                    }
                    cambio.awaitNanos(restante);
                }
                if (r.estado != Estado.HELD) {
                    throw new TimeoutException("Sin permiso para " + nombre);
                }
            } catch (InterruptedException e) {
                liberarEspera(r, ts);
                Thread.currentThread().interrupt();
                throw new TimeoutException("Interrumpido esperando " + nombre);
            } finally {
                candado.unlock();
            }
            long esperaMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio);
            bus.traza(Trazas.ENTRA_SC, null, new Trazas.EntraSc(nombre, ts, esperaMs));
            entro = true;
        } finally {
            if (!entro) {
                candado.lock();
                try {
                    if (ts >= 0) {
                        // Si fallo despues de obtener el permiso, tambien se devuelve
                        if (r.estado == Estado.HELD) {
                            r.estado = Estado.RELEASED;
                            responderDiferidos(r);
                        }
                        liberarEspera(r, ts);
                    }
                } finally {
                    candado.unlock();
                }
                if (r.turno.isHeldByCurrentThread()) {
                    r.turno.unlock();
                }
            }
        }
    }

    @Override
    public void salir(String nombre) {
        Recurso r = recursos.get(nombre);
        if (r == null) {
            return;
        }
        candado.lock();
        try {
            if (r.estado == Estado.HELD) {
                // Pase lo que pase con RabbitMQ, el permiso se suelta
                r.estado = Estado.RELEASED;
                try {
                    bus.traza(Trazas.SALE_SC, null, new Trazas.SaleSc(nombre, r.tsSolicitud));
                } catch (RuntimeException e) {
                    log.warn("No salio SALE_SC de {}: {}", nombre, e.toString());
                }
                responderDiferidos(r);
            }
        } finally {
            candado.unlock();
        }
        if (r.turno.isHeldByCurrentThread()) {
            r.turno.unlock();
        }
    }

    private boolean adquirirTurno(Recurso r, long fin) throws TimeoutException {
        try {
            long restante = fin - System.nanoTime();
            if (restante <= 0) {
                return false;
            }
            return r.turno.tryLock(restante, TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TimeoutException("Interrumpido esperando turno local");
        }
    }

    private void esperarIngreso(long fin) throws TimeoutException {
        while (!detector.ingresoTerminado()) {
            long restante = fin - System.nanoTime();
            if (restante <= 0) {
                throw new TimeoutException("Ingreso no terminado");
            }
            long pausaMs = Math.min(50, Math.max(1, TimeUnit.NANOSECONDS.toMillis(restante)));
            try {
                Thread.sleep(pausaMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new TimeoutException("Interrumpido esperando ingreso");
            }
        }
    }

    private void enviarSolicitud(List<Integer> destinos, String recurso, long ts) {
        for (int nodo : destinos) {
            bus.enviarNodo("pedidos-" + nodo, Tipos.RA_REQUEST, null,
                    Map.of("recurso", recurso, "tsSolicitud", ts));
        }
    }

    private void enviarRespuesta(int nodo, String recurso, long ts) {
        bus.enviarNodo("pedidos-" + nodo, Tipos.RA_REPLY, null,
                Map.of("recurso", recurso, "tsSolicitud", ts));
    }

    private void alRecibirSolicitud(Mensaje m) {
        String recurso = m.datos().path("recurso").asText();
        long ts = m.datos().path("tsSolicitud").asLong();
        int origen = nodoDe(m.origen());
        Recurso r = recursos.computeIfAbsent(recurso, Recurso::new);
        boolean responder;
        candado.lock();
        try {
            boolean nuestroPrimero = r.estado == Estado.WANTED
                    && (r.tsSolicitud < ts || (r.tsSolicitud == ts && yo < origen));
            if (r.estado == Estado.HELD || nuestroPrimero) {
                r.diferidos.put(origen, ts);
                responder = false;
            } else {
                responder = true;
            }
        } finally {
            candado.unlock();
        }
        if (responder) {
            enviarRespuesta(origen, recurso, ts);
        }
    }

    private void alRecibirRespuesta(Mensaje m) {
        String recurso = m.datos().path("recurso").asText();
        long ts = m.datos().path("tsSolicitud").asLong();
        int origen = nodoDe(m.origen());
        Recurso r = recursos.get(recurso);
        if (r == null) {
            return;
        }
        candado.lock();
        try {
            if (r.estado == Estado.WANTED && r.tsSolicitud == ts
                    && r.pendientes.remove(origen) && r.pendientes.isEmpty()) {
                r.estado = Estado.HELD;
                cambio.signalAll();
            }
        } finally {
            candado.unlock();
        }
    }

    private void alCaer(int nodo) {
        candado.lock();
        try {
            for (Recurso r : recursos.values()) {
                r.diferidos.remove(nodo);
                if (r.estado == Estado.WANTED && r.pendientes.remove(nodo) && r.pendientes.isEmpty()) {
                    r.estado = Estado.HELD;
                    cambio.signalAll();
                }
            }
        } finally {
            candado.unlock();
        }
    }

    private void alVolver(int nodo) {
        candado.lock();
        try {
            for (Recurso r : recursos.values()) {
                if (r.estado == Estado.WANTED && r.pendientes.add(nodo)) {
                    try {
                        enviarSolicitud(List.of(nodo), r.nombre, r.tsSolicitud);
                    } catch (RuntimeException e) {
                        log.warn("No salio RA_REQUEST a pedidos-{}: {}", nodo, e.toString());
                    }
                }
            }
        } finally {
            candado.unlock();
        }
    }

    private void reenviarSolicitudes() {
        candado.lock();
        try {
            for (Recurso r : recursos.values()) {
                if (r.estado == Estado.WANTED && !r.pendientes.isEmpty()) {
                    try {
                        enviarSolicitud(List.copyOf(r.pendientes), r.nombre, r.tsSolicitud);
                    } catch (RuntimeException e) {
                        log.warn("No se pudo reenviar RA_REQUEST de {}", r.nombre, e);
                    }
                }
            }
        } finally {
            candado.unlock();
        }
    }

    /** Se llama con el candado tomado. */
    private void liberarEspera(Recurso r, long ts) {
        if (r.estado == Estado.WANTED && r.tsSolicitud == ts) {
            r.estado = Estado.RELEASED;
            r.pendientes.clear();
            responderDiferidos(r);
        }
    }

    /** Se llama con el candado tomado. */
    private void responderDiferidos(Recurso r) {
        if (r.diferidos.isEmpty()) {
            return;
        }
        Map<Integer, Long> copia = new HashMap<>(r.diferidos);
        r.diferidos.clear();
        for (Map.Entry<Integer, Long> e : copia.entrySet()) {
            try {
                enviarRespuesta(e.getKey(), r.nombre, e.getValue());
            } catch (RuntimeException ex) {
                // El otro nodo repite su REQUEST cada segundo y entonces se le responde
                log.warn("No salio RA_REPLY a pedidos-{}: {}", e.getKey(), ex.toString());
            }
        }
    }

    private static int nodoDe(String proceso) {
        int guion = proceso.lastIndexOf('-');
        return Integer.parseInt(proceso.substring(guion + 1));
    }

    @Override
    public void close() {
        reenvios.shutdownNow();
    }
}
