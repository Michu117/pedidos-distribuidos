package ec.unl.tienda.eleccion;

import static org.assertj.core.api.Assertions.assertThat;

import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojDePrueba;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * E3 - pruebas base de Bully y DetectorLatidos con BusEnMemoria y 4 nodos.
 *
 * <p>Isaac: estas son las pruebas iniciales. Completenlas y ajustenlas según el avance de su
 * implementacion.
 */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class EleccionTest {

    private static final List<Integer> NODOS = List.of(1, 2, 3, 4);

    private Nodos red() {
        BusEnMemoria.Red red = new BusEnMemoria.Red();
        RelojDePrueba reloj = new RelojDePrueba();
        Nodos nodos = new Nodos(red);
        for (int i : NODOS) {
            BusEnMemoria bus = red.nodo("pedidos-" + i, reloj);
            DetectorLatidos detector = new DetectorLatidos(bus, i, NODOS);
            Bully bully = new Bully(bus, i, NODOS, detector);
            nodos.agregar(i, bus, detector, bully);
        }
        return nodos;
    }

    private static OptionalInt coordinadorDe(Nodos nodos, int nodo) {
        return nodos.bully(nodo).coordinador();
    }

    @Test
    void seEstabilizaUnCoordinador() throws InterruptedException {
        try (Nodos nodos = red()) {
            esperar(() -> {
                for (int i : NODOS) {
                    OptionalInt c = coordinadorDe(nodos, i);
                    if (c.isEmpty() || c.getAsInt() != 4) {
                        return false;
                    }
                }
                return true;
            }, "todos reconocen al coordinador 4");

            for (int i : NODOS) {
                assertThat(coordinadorDe(nodos, i)).hasValue(4);
            }
        }
    }

    @Test
    void caeElCoordinadorYEligenAlSiguiente() throws InterruptedException {
        try (Nodos nodos = red()) {
            esperar(() -> coordinadorDe(nodos, 1).isPresent()
                    && coordinadorDe(nodos, 1).getAsInt() == 4, "coordinador inicial es 4");

            nodos.red().caer("pedidos-4");
            esperar(() -> {
                for (int i : List.of(1, 2, 3)) {
                    OptionalInt c = coordinadorDe(nodos, i);
                    if (c.isEmpty() || c.getAsInt() != 3) {
                        return false;
                    }
                }
                return true;
            }, "despues de caer el 4, el coordinador es el 3");

            for (int i : List.of(1, 2, 3)) {
                assertThat(coordinadorDe(nodos, i)).hasValue(3);
            }
        }
    }

    private static void esperar(Condicion condicion, String mensaje) throws InterruptedException {
        long limite = System.currentTimeMillis() + 30000;
        while (System.currentTimeMillis() < limite) {
            if (condicion.cumple()) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Tiempo de espera agotado: " + mensaje);
    }

    @FunctionalInterface
    private interface Condicion {
        boolean cumple();
    }

    private static final class Nodos implements AutoCloseable {
        private final BusEnMemoria.Red red;
        private final java.util.Map<Integer, BusEnMemoria> buses = new java.util.HashMap<>();
        private final java.util.Map<Integer, DetectorLatidos> detectores = new java.util.HashMap<>();
        private final java.util.Map<Integer, Bully> bullies = new java.util.HashMap<>();

        Nodos(BusEnMemoria.Red red) {
            this.red = red;
        }

        void agregar(int id, BusEnMemoria bus, DetectorLatidos detector, Bully bully) {
            buses.put(id, bus);
            detectores.put(id, detector);
            bullies.put(id, bully);
        }

        BusEnMemoria.Red red() {
            return red;
        }

        Bully bully(int id) {
            return bullies.get(id);
        }

        @Override
        public void close() {
            bullies.values().forEach(Bully::cerrar);
            detectores.values().forEach(DetectorLatidos::cerrar);
            buses.values().forEach(BusEnMemoria::close);
        }
    }
}
