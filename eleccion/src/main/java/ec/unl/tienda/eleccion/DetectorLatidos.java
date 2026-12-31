package ec.unl.tienda.eleccion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

/**
 * E3 - version base. Detector de caídas por latidos.
 *
 * <p>Envía {@code LATIDO} cada 1 segundo. Un nodo que no envía latido durante 4 segundos se da por
 * caído. Cuando vuelve a enviar un latido, se da por vuelto.
 *
 * <p>Isaac: esta es la primera versión base. Revisala, ajustala y hazla tuya para la entrega final.
 */
public class DetectorLatidos implements DetectorCaidas {

    private final int yo;
    private final Bus bus;
    private final Set<Integer> nodos;
    private final Map<Integer, Long> ultimoLatido = new ConcurrentHashMap<>();
    private final Set<Integer> caidos = new HashSet<>();
    private final Set<IntConsumer> alCaer = new HashSet<>();
    private final Set<IntConsumer> alVolver = new HashSet<>();
    private final ScheduledExecutorService temporizadores;

    private volatile boolean ingresoTerminado = false;

    /** Seteado por Bully cuando este nodo es el coordinador, para incluirlo en el latido. */
    volatile boolean soyCoordinador = false;

    public DetectorLatidos(Bus bus, int yo, List<Integer> nodos) {
        this.bus = bus;
        this.yo = yo;
        this.nodos = new HashSet<>(nodos);
        this.nodos.remove(yo);
        for (int n : nodos) {
            if (n != yo) {
                ultimoLatido.put(n, System.currentTimeMillis());
            }
        }
        this.temporizadores = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "detector-latidos-" + yo);
            t.setDaemon(true);
            return t;
        });

        bus.escuchar(Tipos.LATIDO, m -> {
            int origen = Integer.parseInt(m.origen().replace("pedidos-", ""));
            if (origen == yo) {
                return;
            }
            ultimoLatido.put(origen, System.currentTimeMillis());
            if (caidos.contains(origen)) {
                caidos.remove(origen);
                alVolver.forEach(a -> a.accept(origen));
                bus.traza(Trazas.NODO_VUELVE, null, new Trazas.Nodo(origen));
            }
        });

        temporizadores.scheduleAtFixedRate(this::enviarLatido, 0, 1, TimeUnit.SECONDS);
        temporizadores.scheduleAtFixedRate(this::revisarCaidas, 1, 1, TimeUnit.SECONDS);
        temporizadores.schedule(() -> ingresoTerminado = true, 4, TimeUnit.SECONDS);
    }

    private void enviarLatido() {
        Map<String, Object> datos = Map.of("coordinador", soyCoordinador ? yo : -1);
        bus.enviarNodo("pedidos-todos", Tipos.LATIDO, null, datos);
    }

    private void revisarCaidas() {
        long ahora = System.currentTimeMillis();
        for (int n : nodos) {
            if (!caidos.contains(n) && ahora - ultimoLatido.getOrDefault(n, 0L) > 4000) {
                caidos.add(n);
                alCaer.forEach(a -> a.accept(n));
                bus.traza(Trazas.NODO_CAIDO, null, new Trazas.Nodo(n));
            }
        }
    }

    @Override
    public Set<Integer> vivos() {
        Set<Integer> resultado = new HashSet<>(nodos);
        resultado.removeAll(caidos);
        return resultado;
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
        return ingresoTerminado;
    }

    void cerrar() {
        temporizadores.shutdownNow();
    }
}
