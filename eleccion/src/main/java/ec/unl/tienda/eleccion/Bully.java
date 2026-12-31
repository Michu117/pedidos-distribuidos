package ec.unl.tienda.eleccion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Eleccion;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

/**
 * E3 - version base. Algoritmo de eleccion Bully para los nodos de Pedidos.
 *
 * <p>Reglas (seccion 7.3 de la constitucion):
 * <ul>
 *   <li>Se inicia eleccion si no hay coordinador, si cayo o si tiene id menor que el propio.</li>
 *   <li>Un nodo recien arrancado espera los 4 s de ingreso antes de participar.</li>
 *   <li>1. Envía BULLY_ELECTION a los nodos de id mayor.</li>
 *   <li>2. Quien la recibe responde BULLY_OK e inicia su propia eleccion.</li>
 *   <li>3. Si nadie responde en 2 s, se declara coordinador y envía BULLY_COORDINATOR.</li>
 *   <li>4. Si recibio OK pero no llega COORDINATOR en 4 s, vuelve a empezar.</li>
 *   <li>Un LATIDO cuyo emisor se declara coordinador y tiene id mayor vale como COORDINATOR.</li>
 * </ul>
 *
 * <p>Isaac: esta es la primera versión base. Revisala, ajustala y hazla tuya para la entrega final.
 */
public class Bully implements Eleccion {

    private final int yo;
    private final Bus bus;
    private final DetectorCaidas detector;
    private final Set<Integer> nodosMayores = new TreeSet<>();
    private final Set<IntConsumer> alCambiar = new HashSet<>();
    private final ScheduledExecutorService temporizadores;

    private volatile OptionalInt coordinador = OptionalInt.empty();
    private volatile boolean eligiendo = false;
    private volatile boolean esperoCoordinator = false;

    public Bully(Bus bus, int yo, List<Integer> nodos, DetectorCaidas detector) {
        this.bus = bus;
        this.yo = yo;
        this.detector = detector;
        this.temporizadores = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "bully-" + yo);
            t.setDaemon(true);
            return t;
        });

        for (int n : nodos) {
            if (n > yo) {
                nodosMayores.add(n);
            }
        }

        bus.escuchar(Tipos.BULLY_ELECTION, m -> {
            int origen = idDe(m.origen());
            if (origen > yo && detector.vivos().contains(origen)) {
                responderOk(origen);
                iniciarEleccion();
            }
        });

        bus.escuchar(Tipos.BULLY_OK, m -> {
            esperoCoordinator = false;
        });

        bus.escuchar(Tipos.BULLY_COORDINATOR, m -> {
            int nuevo = idDe(m.origen());
            esperoCoordinator = false;
            eligiendo = false;
            establecerCoordinador(nuevo);
        });

        bus.escuchar(Tipos.LATIDO, m -> {
            int origen = idDe(m.origen());
            int coordinadorDelLatido = m.datos().path("coordinador").asInt(-1);
            if (coordinadorDelLatido > yo && detector.vivos().contains(origen)) {
                establecerCoordinador(coordinadorDelLatido);
            }
        });

        // Luego de los 4 s de ingreso, si no hay coordinador, empezar eleccion
        temporizadores.schedule(this::quizasIniciarEleccion, 4, TimeUnit.SECONDS);
        // Reviso periodicamente si hace falta elegir
        temporizadores.scheduleAtFixedRate(this::quizasIniciarEleccion, 5, 5, TimeUnit.SECONDS);
    }

    private int idDe(String origen) {
        return Integer.parseInt(origen.replace("pedidos-", ""));
    }

    private void responderOk(int destino) {
        bus.enviarNodo("pedidos-" + destino, Tipos.BULLY_OK, null, Map.of());
    }

    private void iniciarEleccion() {
        if (eligiendo) {
            return;
        }
        eligiendo = true;
        esperoCoordinator = false;

        Set<Integer> mayoresVivos = new TreeSet<>();
        for (int n : nodosMayores) {
            if (detector.vivos().contains(n)) {
                mayoresVivos.add(n);
            }
        }

        for (int n : mayoresVivos) {
            bus.enviarNodo("pedidos-" + n, Tipos.BULLY_ELECTION, null, Map.of());
        }

        if (mayoresVivos.isEmpty()) {
            declararseCoordinador();
        } else {
            esperoCoordinator = true;
            temporizadores.schedule(() -> {
                if (esperoCoordinator) {
                    declararseCoordinador();
                }
            }, 2, TimeUnit.SECONDS);
            // Si recibio OK pero no llega COORDINATOR en 4 s, volver a empezar
            temporizadores.schedule(() -> {
                if (esperoCoordinator && coordinador.isEmpty()) {
                    esperoCoordinator = false;
                    eligiendo = false;
                    iniciarEleccion();
                }
            }, 4, TimeUnit.SECONDS);
        }
    }

    private void declararseCoordinador() {
        esperoCoordinator = false;
        eligiendo = false;
        establecerCoordinador(yo);
        for (int n : nodosMayores) {
            bus.enviarNodo("pedidos-" + n, Tipos.BULLY_COORDINATOR, null, Map.of());
        }
        // También a los menores por si acaso
        for (int n : detector.vivos()) {
            if (n < yo) {
                bus.enviarNodo("pedidos-" + n, Tipos.BULLY_COORDINATOR, null, Map.of());
            }
        }
    }

    private void establecerCoordinador(int nuevo) {
        OptionalInt anterior = coordinador;
        coordinador = OptionalInt.of(nuevo);
        if (anterior.isEmpty() || anterior.getAsInt() != nuevo) {
            bus.traza(Trazas.COORDINADOR, null, new Trazas.Coordinador(nuevo, 0));
            alCambiar.forEach(a -> a.accept(nuevo));
        }
    }

    private void quizasIniciarEleccion() {
        if (!detector.ingresoTerminado()) {
            return;
        }
        if (coordinador.isEmpty()) {
            iniciarEleccion();
        } else {
            int actual = coordinador.getAsInt();
            if (!detector.vivos().contains(actual) || actual < yo) {
                coordinador = OptionalInt.empty();
                iniciarEleccion();
            }
        }
    }

    @Override
    public OptionalInt coordinador() {
        return coordinador;
    }

    @Override
    public boolean soyCoordinador() {
        return coordinador.isPresent() && coordinador.getAsInt() == yo;
    }

    @Override
    public void alCambiar(IntConsumer accion) {
        alCambiar.add(accion);
    }

    void cerrar() {
        temporizadores.shutdownNow();
    }
}
