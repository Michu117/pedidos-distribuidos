package ec.unl.tienda.exclusion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.DetectorProvisional;
import ec.unl.tienda.comun.provisional.RelojDePrueba;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RicartAgrawalaTest {

    private static final String RECURSO = "producto:7";
    private static final List<Integer> NODOS = List.of(1, 2, 3, 4);

    private final BusEnMemoria.Red red = new BusEnMemoria.Red();
    private final RelojDePrueba reloj = new RelojDePrueba();
    private final Map<Integer, BusEnMemoria> buses = new HashMap<>();
    private final Map<Integer, RicartAgrawala> nodos = new HashMap<>();

    @BeforeEach
    void conectar() {
        for (int i : NODOS) {
            BusEnMemoria bus = red.nodo("pedidos-" + i, reloj);
            buses.put(i, bus);
            nodos.put(i, new RicartAgrawala(bus, reloj, new DetectorProvisional(i, NODOS), i, 60_000));
        }
    }

    @AfterEach
    void cerrar() {
        nodos.values().forEach(RicartAgrawala::close);
        red.close();
    }

    @Test
    void unSoloNodoEntraALaVezYSonSeisMensajesPorEntrada() throws Exception {
        int porNodo = 3;
        int total = NODOS.size() * porNodo;
        ExecutorService hilos = Executors.newFixedThreadPool(total);
        CountDownLatch listos = new CountDownLatch(total);
        CountDownLatch salida = new CountDownLatch(1);
        AtomicInteger dentro = new AtomicInteger();
        AtomicInteger maximo = new AtomicInteger();
        List<Future<?>> tareas = new ArrayList<>();
        try {
            for (int i : NODOS) {
                for (int j = 0; j < porNodo; j++) {
                    tareas.add(hilos.submit(() -> {
                        listos.countDown();
                        salida.await();
                        nodos.get(i).entrar(RECURSO, Duration.ofSeconds(5));
                        try {
                            int ahora = dentro.incrementAndGet();
                            maximo.accumulateAndGet(ahora, Math::max);
                            Thread.sleep(10);
                            dentro.decrementAndGet();
                        } finally {
                            nodos.get(i).salir(RECURSO);
                        }
                        return null;
                    }));
                }
            }
            assertThat(listos.await(2, TimeUnit.SECONDS)).isTrue();
            salida.countDown();
            for (Future<?> tarea : tareas) {
                tarea.get(10, TimeUnit.SECONDS);
            }
        } finally {
            hilos.shutdownNow();
        }

        assertThat(maximo.get()).isEqualTo(1);
        assertThat(red.trazas(Trazas.PIDE_SC)).hasSize(total);
        assertThat(red.trazas(Trazas.ENTRA_SC)).hasSize(total);
        assertThat(red.trazas(Trazas.SALE_SC)).hasSize(total);
        Mensaje traza = red.trazas(Trazas.ENTRA_SC).getFirst();
        assertThat(traza.datos().path("detalle").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("recurso", "tsSolicitud", "esperaMs");
        assertThat(red.trazas(Trazas.SALE_SC).getFirst().datos().path("detalle").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("recurso", "tsSolicitud");

        for (int i : NODOS) {
            String solicitante = "pedidos-" + i;
            List<Long> marcas = red.mensajes(Tipos.RA_REQUEST).stream()
                    .filter(m -> m.origen().equals(solicitante))
                    .filter(m -> m.datos().path("recurso").asText().equals(RECURSO))
                    .map(m -> m.datos().path("tsSolicitud").asLong())
                    .distinct()
                    .toList();
            assertThat(marcas).hasSize(porNodo);
            for (long ts : marcas) {
                long solicitudes = red.mensajes(Tipos.RA_REQUEST).stream()
                        .filter(m -> m.origen().equals(solicitante))
                        .filter(m -> m.datos().path("recurso").asText().equals(RECURSO))
                        .filter(m -> m.datos().path("tsSolicitud").asLong() == ts)
                        .count();
                long respuestas = red.mensajes(Tipos.RA_REPLY).stream()
                        .filter(m -> m.destino().equals(solicitante))
                        .filter(m -> m.datos().path("recurso").asText().equals(RECURSO))
                        .filter(m -> m.datos().path("tsSolicitud").asLong() == ts)
                        .count();
                assertThat(solicitudes).isEqualTo(3);
                assertThat(respuestas).isEqualTo(3);
            }
        }
    }

    /** Cada nodo entra varias veces a la vez. Devuelve el maximo de nodos que hubo dentro. */
    private int entrarTodos(Map<Integer, RicartAgrawala> quienes, int porNodo, Duration limite) throws Exception {
        AtomicInteger dentro = new AtomicInteger();
        AtomicInteger maximo = new AtomicInteger();
        List<Future<?>> tareas = new ArrayList<>();
        try (ExecutorService hilos = Executors.newVirtualThreadPerTaskExecutor()) {
            for (RicartAgrawala nodo : quienes.values()) {
                for (int j = 0; j < porNodo; j++) {
                    tareas.add(hilos.submit(() -> {
                        nodo.entrar(RECURSO, limite);
                        try {
                            maximo.accumulateAndGet(dentro.incrementAndGet(), Math::max);
                            Thread.sleep(1);
                            dentro.decrementAndGet();
                        } finally {
                            nodo.salir(RECURSO);
                        }
                        return null;
                    }));
                }
            }
            for (Future<?> tarea : tareas) {
                tarea.get(60, TimeUnit.SECONDS);
            }
        }
        return maximo.get();
    }

    /** Cambia los nodos por otros con reenvio rapido y un detector que maneja la prueba. */
    private Map<Integer, DetectorManual> conDetectorManual() {
        nodos.values().forEach(RicartAgrawala::close);
        nodos.clear();
        Map<Integer, DetectorManual> detectores = new HashMap<>();
        for (int i : NODOS) {
            DetectorManual detector = new DetectorManual(i);
            detectores.put(i, detector);
            red.reiniciar("pedidos-" + i, reloj, bus -> {
                buses.put(i, bus);
                nodos.put(i, new RicartAgrawala(bus, reloj, detector, i, 50));
            });
        }
        return detectores;
    }

    private void esperarMensaje(String tipo, String destino) throws InterruptedException {
        for (int i = 0; i < 500; i++) {
            if (red.mensajes(tipo).stream().anyMatch(m -> m.destino().equals(destino))) {
                return;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("No llego " + tipo + " a " + destino);
    }

    private static final class DetectorManual implements DetectorCaidas {
        private final Set<Integer> vivos = ConcurrentHashMap.newKeySet();
        private final List<IntConsumer> alCaer = new CopyOnWriteArrayList<>();
        private final List<IntConsumer> alVolver = new CopyOnWriteArrayList<>();

        DetectorManual(int yo) {
            vivos.addAll(NODOS);
            vivos.remove(yo);
        }

        void cae(int nodo) {
            vivos.remove(nodo);
            alCaer.forEach(a -> a.accept(nodo));
        }

        void vuelve(int nodo) {
            vivos.add(nodo);
            alVolver.forEach(a -> a.accept(nodo));
        }

        @Override
        public Set<Integer> vivos() {
            return Set.copyOf(vivos);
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
            return true;
        }
    }

    @Test
    void doscientasEntradasSimultaneasNuncaDejanDosDentro() throws Exception {
        assertThat(entrarTodos(nodos, 50, Duration.ofSeconds(50))).isEqualTo(1);
        assertThat(red.trazas(Trazas.ENTRA_SC)).hasSize(200);
    }

    @Test
    void conVeintePorCientoDePerdidaTodosEntran() throws Exception {
        conDetectorManual();
        buses.values().forEach(b -> b.fallos().configurar(0.2, 0));
        assertThat(entrarTodos(nodos, 10, Duration.ofSeconds(50))).isEqualTo(1);
        assertThat(red.trazas(Trazas.ENTRA_SC)).hasSize(40);
        assertThat(red.trazas(Trazas.MENSAJE_PERDIDO)).isNotEmpty();
    }

    @Test
    void entraPrimeroElDeMenorMarca() throws Exception {
        List<Integer> orden = Collections.synchronizedList(new ArrayList<>());
        nodos.get(1).entrar(RECURSO, Duration.ofSeconds(5));
        try (ExecutorService hilos = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i : List.of(4, 2, 3)) { // piden en este orden mientras el 1 esta dentro
                int marcas = red.trazas(Trazas.PIDE_SC).size();
                hilos.submit(() -> {
                    nodos.get(i).entrar(RECURSO, Duration.ofSeconds(5));
                    orden.add(i);
                    nodos.get(i).salir(RECURSO);
                    return null;
                });
                while (red.trazas(Trazas.PIDE_SC).size() == marcas) {
                    Thread.sleep(5);
                }
                Thread.sleep(50);
            }
            nodos.get(1).salir(RECURSO);
        }
        assertThat(orden).containsExactly(4, 2, 3);
    }

    @Test
    void conLaMismaMarcaGanaElIdMenor() throws Exception {
        // El 3 pide con la marca que tiene la solicitud del 2: el 2 difiere, porque su id es menor
        red.caer("pedidos-1");
        try (ExecutorService hilos = Executors.newVirtualThreadPerTaskExecutor()) {
            hilos.submit(() -> {
                nodos.get(2).entrar(RECURSO, Duration.ofSeconds(1));
                return null;
            });
            esperarMensaje(Tipos.RA_REQUEST, "pedidos-3");
            long ts = red.trazas(Trazas.PIDE_SC).getFirst().datos().path("detalle").path("tsSolicitud").asLong();
            Map<String, Object> misma = Map.of("recurso", RECURSO, "tsSolicitud", ts);
            buses.get(3).enviarNodo("pedidos-2", Tipos.RA_REQUEST, null, misma);
            Thread.sleep(200);
            assertThat(red.mensajes(Tipos.RA_REPLY)).noneMatch(m -> m.origen().equals("pedidos-2"));
        }
        // Al rendirse por el limite, contesta lo que habia diferido
        esperarMensaje(Tipos.RA_REPLY, "pedidos-3");
    }

    @Test
    void siUnNodoCaeMientrasLoEsperanSigueAdelante() throws Exception {
        Map<Integer, DetectorManual> detectores = conDetectorManual();
        red.caer("pedidos-4");
        try (ExecutorService hilos = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> entrada = hilos.submit(() -> {
                nodos.get(1).entrar(RECURSO, Duration.ofSeconds(10));
                nodos.get(1).salir(RECURSO);
                return null;
            });
            Thread.sleep(200);
            assertThat(entrada.isDone()).isFalse();
            detectores.get(1).cae(4);
            entrada.get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void siUnNodoVuelveMientrasOtroEsperaTambienCuentaSuRespuesta() throws Exception {
        Map<Integer, DetectorManual> detectores = conDetectorManual();
        detectores.get(1).cae(4);
        red.caer("pedidos-3"); // el 1 queda esperando al 3
        detectores.get(4).cae(3);
        detectores.get(4).cae(1);
        detectores.get(4).cae(2);
        nodos.get(4).entrar(RECURSO, Duration.ofSeconds(5)); // el 4 esta dentro
        try (ExecutorService hilos = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> entrada = hilos.submit(() -> {
                nodos.get(1).entrar(RECURSO, Duration.ofSeconds(20));
                nodos.get(1).salir(RECURSO);
                return null;
            });
            esperarMensaje(Tipos.RA_REQUEST, "pedidos-3");
            detectores.get(1).vuelve(4);
            Thread.sleep(200);
            detectores.get(1).cae(3); // ya solo falta el 4, que sigue dentro
            Thread.sleep(200);
            assertThat(entrada.isDone()).isFalse();
            nodos.get(4).salir(RECURSO);
            entrada.get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void elUltimoNodoVivoEntraSinPedirPermiso() throws Exception {
        Map<Integer, DetectorManual> detectores = conDetectorManual();
        List.of(2, 3, 4).forEach(detectores.get(1)::cae);
        nodos.get(1).entrar(RECURSO, Duration.ofSeconds(1));
        nodos.get(1).salir(RECURSO);
        assertThat(red.mensajes(Tipos.RA_REQUEST)).isEmpty();
        assertThat(red.trazas(Trazas.ENTRA_SC)).hasSize(1);
    }

    @Test
    void dosProductosDistintosSeAtiendenALaVez() throws Exception {
        nodos.get(1).entrar(RECURSO, Duration.ofSeconds(2));
        nodos.get(2).entrar("producto:8", Duration.ofSeconds(2)); // no espera a que salga el 1
        nodos.get(2).salir("producto:8");
        nodos.get(1).salir(RECURSO);
    }

    @Test
    void siUnNodoNoRespondeSeCumpleElLimite() {
        red.caer("pedidos-2");
        // Al caer antes de pedir, el detector provisional no entera a los demas; se usa un limite corto.
        assertThatThrownBy(() -> nodos.get(1).entrar(RECURSO, Duration.ofMillis(100)))
                .isInstanceOf(TimeoutException.class);
        assertThat(red.trazas(Trazas.ENTRA_SC)).isEmpty();
        assertThat(red.trazas(Trazas.SALE_SC)).isEmpty();
    }
}
