package ec.unl.tienda.reloj;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

class RelojLamportConcurrenciaTest {

    @Test
    void recepcionesConcurrentesNoPierdenIncrementos() throws Exception {
        var reloj = new RelojLamportImpl();
        reloj.igualar(1000);

        Set<Long> marcas = ConcurrentHashMap.newKeySet();
        var inicio = new CountDownLatch(1);
        var ejecutor = Executors.newFixedThreadPool(10);
        List<Future<?>> tareas = new ArrayList<>();

        try {
            for (int i = 0; i < 10; i++) {
                tareas.add(ejecutor.submit(() -> {
                    inicio.await();

                    for (int j = 0; j < 1000; j++) {
                        marcas.add(reloj.alRecibir(1000));
                    }

                    return null;
                }));
            }

            inicio.countDown();

            for (var tarea : tareas) {
                tarea.get(10, TimeUnit.SECONDS);
            }

            assertThat(marcas).hasSize(10000);
            assertThat(reloj.actual()).isEqualTo(11000);

        } finally {
            ejecutor.shutdownNow();
        }
    }

    @Test
    void eventosRecepcionesYLatidosConcurrentes() throws Exception {
        var reloj = new RelojLamportImpl();
        reloj.igualar(100);

        Set<Long> marcas = ConcurrentHashMap.newKeySet();
        var inicio = new CountDownLatch(1);
        var ejecutor = Executors.newFixedThreadPool(3);

        try {
            var eventos = ejecutor.submit(() -> {
                inicio.await();

                for (int i = 0; i < 1000; i++) {
                    marcas.add(reloj.evento());
                }

                return null;
            });

            var recepciones = ejecutor.submit(() -> {
                inicio.await();

                for (int i = 0; i < 1000; i++) {
                    marcas.add(reloj.alRecibir(100));
                }

                return null;
            });

            var latidos = ejecutor.submit(() -> {
                inicio.await();

                for (int i = 0; i < 1000; i++) {
                    reloj.igualar(50);
                }

                return null;
            });

            inicio.countDown();

            eventos.get(10, TimeUnit.SECONDS);
            recepciones.get(10, TimeUnit.SECONDS);
            latidos.get(10, TimeUnit.SECONDS);

            assertThat(marcas).hasSize(2000);
            assertThat(reloj.actual()).isEqualTo(2100);

        } finally {
            ejecutor.shutdownNow();
        }
    }

    @Test
    void latidosConcurrentesConservanElMaximo() throws Exception {
        var reloj = new RelojLamportImpl();
        var ejecutor = Executors.newFixedThreadPool(10);
        List<Future<?>> tareas = new ArrayList<>();

        try {
            for (int i = 1; i <= 1000; i++) {
                long remoto = i;
                tareas.add(ejecutor.submit(() -> reloj.igualar(remoto)));
            }

            for (var tarea : tareas) {
                tarea.get(10, TimeUnit.SECONDS);
            }

            assertThat(reloj.actual()).isEqualTo(1000);

        } finally {
            ejecutor.shutdownNow();
        }
    }

    @Test
    void cadaProcesoTieneUnRelojIndependiente() {
        var a = new RelojLamportImpl();
        var b = new RelojLamportImpl();

        a.evento();
        a.evento();

        assertThat(a.actual()).isEqualTo(2);
        assertThat(b.actual()).isZero();

        b.alRecibir(a.actual());

        assertThat(b.actual()).isEqualTo(3);
        assertThat(a.actual()).isEqualTo(2);
    }
}
