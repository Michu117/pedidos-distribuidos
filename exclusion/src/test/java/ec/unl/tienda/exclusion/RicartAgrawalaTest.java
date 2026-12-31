package ec.unl.tienda.exclusion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.DetectorProvisional;
import ec.unl.tienda.comun.provisional.RelojDePrueba;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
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
