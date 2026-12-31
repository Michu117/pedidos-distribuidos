package ec.unl.tienda.reloj;

import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class RelojLamportImplTest {

    @Test
    void relojInicialEnCero() {
        var reloj = new RelojLamportImpl();

        assertThat(reloj.actual()).isZero();
    }

    @Test
    void eventoIncrementaLaMarca() {
        var reloj = new RelojLamportImpl();

        assertThat(reloj.evento()).isEqualTo(1);
        assertThat(reloj.evento()).isEqualTo(2);
        assertThat(reloj.actual()).isEqualTo(2);
    }

    @Test
    void recibirMarcaSuperior() {
        var reloj = new RelojLamportImpl();

        assertThat(reloj.alRecibir(10)).isEqualTo(11);
        assertThat(reloj.actual()).isEqualTo(11);
    }

    @Test
    void recibirMarcaInferior() {
        var reloj = new RelojLamportImpl();
        reloj.igualar(10);

        assertThat(reloj.alRecibir(3)).isEqualTo(11);
    }

    @Test
    void recibirMarcaIgual() {
        var reloj = new RelojLamportImpl();
        reloj.igualar(5);

        assertThat(reloj.alRecibir(5)).isEqualTo(6);
    }

    @Test
    void latidoIgualaSinIncrementar() {
        var reloj = new RelojLamportImpl();

        reloj.igualar(20);
        assertThat(reloj.actual()).isEqualTo(20);

        reloj.igualar(20);
        assertThat(reloj.actual()).isEqualTo(20);

        reloj.igualar(5);
        assertThat(reloj.actual()).isEqualTo(20);
    }

    @Test
    void consultarNoModificaElReloj() {
        var reloj = new RelojLamportImpl();
        reloj.evento();

        assertThat(reloj.actual()).isEqualTo(1);
        assertThat(reloj.actual()).isEqualTo(1);
    }

    @Test
    void cadenaCausalDeTresNodos() {
        var a = new RelojLamportImpl();
        var b = new RelojLamportImpl();
        var c = new RelojLamportImpl();

        long envioA = a.evento();
        long recepcionB = b.alRecibir(envioA);

        long envioB = b.evento();
        long recepcionC = c.alRecibir(envioB);

        long envioC = c.evento();
        long recepcionA = a.alRecibir(envioC);

        assertThat(recepcionB).isGreaterThan(envioA);
        assertThat(envioB).isGreaterThan(recepcionB);
        assertThat(recepcionC).isGreaterThan(envioB);
        assertThat(envioC).isGreaterThan(recepcionC);
        assertThat(recepcionA).isGreaterThan(envioC);
    }

    @Test
    void diezHilosGeneranDiezMilMarcasUnicas() throws Exception {
        var reloj = new RelojLamportImpl();

        Set<Long> marcas = ConcurrentHashMap.newKeySet();
        var inicio = new CountDownLatch(1);

        ExecutorService ejecutor = Executors.newFixedThreadPool(10);
        List<Future<?>> tareas = new ArrayList<>();

        try {
            for (int i = 0; i < 10; i++) {
                tareas.add(ejecutor.submit(() -> {
                    inicio.await();

                    for (int j = 0; j < 1000; j++) {
                        marcas.add(reloj.evento());
                    }

                    return null;
                }));
            }

            inicio.countDown();

            for (Future<?> tarea : tareas) {
                tarea.get(10, TimeUnit.SECONDS);
            }

            assertThat(reloj.actual()).isEqualTo(10000);
            assertThat(marcas).hasSize(10000);
            assertThat(marcas).contains(1L, 10000L);

        } finally {
            ejecutor.shutdownNow();
        }
    }

    @Test
    void desempatePorOrigen() {
        record Marca(long lamport, String origen) {}

        var marcas = List.of(
            new Marca(5, "pedidos-3"),
            new Marca(5, "pedidos-1"),
            new Marca(4, "pedidos-2")
        );

        var ordenadas = marcas.stream()
            .sorted(Comparator.comparingLong(Marca::lamport)
                .thenComparing(Marca::origen))
            .toList();

        assertThat(ordenadas).containsExactly(
            new Marca(4, "pedidos-2"),
            new Marca(5, "pedidos-1"),
            new Marca(5, "pedidos-3")
        );
    }
}
