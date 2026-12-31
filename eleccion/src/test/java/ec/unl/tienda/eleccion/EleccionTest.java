package ec.unl.tienda.eleccion;

import static org.assertj.core.api.Assertions.assertThat;

import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.bus.FallosDeRed;
import ec.unl.tienda.comun.provisional.RelojDePrueba;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Bully y el detector con BusEnMemoria y 4 nodos. Los tiempos son los reales divididos para 10. */
class EleccionTest {

    private static final List<Integer> TODOS = List.of(1, 2, 3, 4);
    private static final DetectorLatidos.Tiempos LATIDOS = new DetectorLatidos.Tiempos(
            Duration.ofMillis(100), Duration.ofMillis(400), Duration.ofMillis(400));
    private static final Bully.Tiempos ESPERAS = new Bully.Tiempos(Duration.ofMillis(200), Duration.ofMillis(400));

    private final BusEnMemoria.Red red = new BusEnMemoria.Red();
    private final RelojDePrueba reloj = new RelojDePrueba();
    private final Map<Integer, FallosDeRed> fallos = new HashMap<>();
    private final Map<Integer, DetectorLatidos> detectores = new HashMap<>();
    private final Map<Integer, Bully> nodos = new HashMap<>();

    private void arrancar(int... ids) {
        for (int i : ids) {
            FallosDeRed f = new FallosDeRed();
            fallos.put(i, f);
            armar(i, red.nodo("pedidos-" + i, reloj, f));
        }
    }

    private void armar(int i, BusEnMemoria bus) {
        DetectorLatidos detector = new DetectorLatidos(bus, i, TODOS, LATIDOS);
        Bully bully = new Bully(bus, i, TODOS, detector, ESPERAS);
        detector.anunciar(bully::coordinador);
        detectores.put(i, detector);
        nodos.put(i, bully);
    }

    /** docker kill: el proceso pierde su memoria. */
    private void matar(int i) {
        red.caer("pedidos-" + i);
        nodos.remove(i).close();
        detectores.remove(i).close();
    }

    private void revivir(int i) {
        red.reiniciar("pedidos-" + i, reloj, bus -> armar(i, bus));
    }

    private boolean todosReconocen(int coordinador) {
        return nodos.values().stream().allMatch(b -> b.coordinador().equals(OptionalInt.of(coordinador)));
    }

    private static void esperar(String que, BooleanSupplier condicion) throws InterruptedException {
        long fin = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condicion.getAsBoolean()) {
            assertThat(System.nanoTime()).as(que).isLessThan(fin);
            Thread.sleep(10);
        }
    }

    @AfterEach
    void cerrar() {
        nodos.values().forEach(Bully::close);
        detectores.values().forEach(DetectorLatidos::close);
        red.close();
    }

    @Test
    void alArrancarCoordinaElCuatro() throws Exception {
        arrancar(1, 2, 3, 4);
        esperar("todos reconocen al 4", () -> todosReconocen(4));
        assertThat(nodos.get(4).soyCoordinador()).isTrue();
        assertThat(nodos.get(1).soyCoordinador()).isFalse();
    }

    @Test
    void conCoordinadorNoSeRepitenElecciones() throws Exception {
        arrancar(1, 2, 3, 4);
        esperar("todos reconocen al 4", () -> todosReconocen(4));
        Thread.sleep(300);
        int antes = red.mensajes(Tipos.BULLY_COORDINATOR).size();
        Thread.sleep(1500);
        assertThat(red.mensajes(Tipos.BULLY_COORDINATOR)).hasSize(antes);
    }

    @Test
    void siCaeElCuatroLosDemasReconocenAlTres() throws Exception {
        arrancar(1, 2, 3, 4);
        esperar("todos reconocen al 4", () -> todosReconocen(4));
        int antes = red.trazas(Trazas.COORDINADOR).size();
        matar(4);
        esperar("todos reconocen al 3", () -> todosReconocen(3));

        // Nadie menor llego a declararse: el 1 y el 2 recibieron OK
        assertThat(red.trazas(Trazas.COORDINADOR).stream().skip(antes)
                .map(m -> m.datos().path("detalle").path("coordinador").asInt())).containsOnly(3);
        assertThat(red.mensajes(Tipos.BULLY_OK)).isNotEmpty().allSatisfy(m ->
                assertThat(Nodos.numero(m.origen())).isGreaterThan(Nodos.numero(m.destino())));
        assertThat(detectores.get(1).vivos()).isEqualTo(Set.of(2, 3));
        assertThat(red.trazas(Trazas.NODO_CAIDO)).hasSize(3);
        // Quien inicia la eleccion espera los OK antes de declararse
        assertThat(red.trazas(Trazas.COORDINADOR).stream().skip(antes)
                .filter(m -> m.origen().equals("pedidos-3")).findFirst().orElseThrow()
                .datos().path("detalle").path("eleccionMs").asLong()).isGreaterThanOrEqualTo(200);
    }

    @Test
    void siVuelveElCuatroRecuperaLaCoordinacion() throws Exception {
        arrancar(1, 2, 3, 4);
        esperar("todos reconocen al 4", () -> todosReconocen(4));
        matar(4);
        esperar("todos reconocen al 3", () -> todosReconocen(3));

        long inicio = System.nanoTime();
        revivir(4);
        esperar("todos reconocen al 4 otra vez", () -> todosReconocen(4));
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isGreaterThanOrEqualTo(LATIDOS.ingreso());
        assertThat(red.trazas(Trazas.NODO_VUELVE)).hasSize(3);
    }

    @Test
    void siCaenElCuatroYElTresQuedaElDos() throws Exception {
        arrancar(1, 2, 3, 4);
        esperar("todos reconocen al 4", () -> todosReconocen(4));
        matar(4);
        matar(3);
        esperar("todos reconocen al 2", () -> todosReconocen(2));
    }

    @Test
    void elUltimoNodoVivoCoordina() throws Exception {
        arrancar(1);
        esperar("el 1 se queda solo", () -> todosReconocen(1));
    }

    @Test
    void unLatidoCorrigeElAnuncioPerdido() throws Exception {
        arrancar(1, 2, 3, 4);
        // El 4 pierde todos sus BULLY_*, pero no sus latidos
        fallos.get(4).configurar(1, 0);
        esperar("todos reconocen al 4", () -> todosReconocen(4));
        assertThat(red.mensajes(Tipos.BULLY_COORDINATOR)).noneMatch(m -> m.origen().equals("pedidos-4"));
    }

    @Test
    void conVeintePorCientoDePerdidaQuedaUnSoloCoordinador() throws Exception {
        arrancar(1, 2, 3, 4);
        fallos.values().forEach(f -> f.configurar(0.2, 0));
        esperar("todos reconocen al 4", () -> todosReconocen(4));
        matar(4);
        esperar("todos reconocen al 3", () -> todosReconocen(3));
        Thread.sleep(500);
        assertThat(todosReconocen(3)).isTrue();
    }

    @Test
    void variosNodosInicianALaVezYQuedaUno() throws Exception {
        arrancar(1, 2, 3); // sin el 4, los tres empiezan al terminar su ingreso
        esperar("todos reconocen al 3", () -> todosReconocen(3));
        Thread.sleep(500);
        assertThat(todosReconocen(3)).isTrue();
        assertThat(nodos.values().stream().filter(Bully::soyCoordinador)).hasSize(1);
    }
}
