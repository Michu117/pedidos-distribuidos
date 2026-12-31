package ec.unl.tienda.monitor;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.MensajeJson;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class RegistroMensajesTest {

    private final RegistroMensajes registro =
        new RegistroMensajes();

    private final Instant inicio =
        Instant.parse("2026-12-30T18:00:00Z");

    private MensajeObservado mensaje(
            long marca, String correlacion) {

        var original = new Mensaje(
            UUID.randomUUID(),
            Tipos.RA_REQUEST,
            1,
            "pedidos-1",
            "pedidos-2",
            marca,
            inicio,
            correlacion,
            MensajeJson.arbol(Map.of())
        );

        return MensajeObservado.desde(
            original,
            inicio.plusSeconds(marca)
        );
    }

    @Test
    void registroInicialmenteVacio() {
        assertThat(registro.cantidad()).isZero();
        assertThat(registro.listar()).isEmpty();
    }

    @Test
    void conservaOrdenDeLlegada() {
        registro.registrar(mensaje(30, "p1"));
        registro.registrar(mensaje(10, "p2"));
        registro.registrar(mensaje(20, "p3"));

        assertThat(registro.listar())
            .extracting(MensajeObservado::lamport)
            .containsExactly(30L, 10L, 20L);
    }

    @Test
    void alLlenarseBorraElMasAntiguo() {
        for (int i = 1; i <= RegistroMensajes.LIMITE + 1; i++) {
            registro.registrar(mensaje(i, "p1"));
        }

        assertThat(registro.cantidad()).isEqualTo(RegistroMensajes.LIMITE);

        var mensajes = registro.listar();

        assertThat(mensajes.getFirst().lamport())
            .isEqualTo(2);

        assertThat(mensajes.getLast().lamport())
            .isEqualTo(RegistroMensajes.LIMITE + 1);
    }

    @Test
    void filtraPorCorrelacion() {
        registro.registrar(mensaje(1, "pedido-a"));
        registro.registrar(mensaje(2, "pedido-b"));
        registro.registrar(mensaje(3, "pedido-a"));

        assertThat(registro.filtrar(
            null, null, "pedido-a"
        ))
            .extracting(MensajeObservado::lamport)
            .containsExactly(1L, 3L);
    }

    @Test
    void filtraPorHoraDeRecepcion() {
        for (int i = 1; i <= 5; i++) {
            registro.registrar(mensaje(i, "p1"));
        }

        assertThat(registro.filtrar(
            inicio.plusSeconds(2),
            inicio.plusSeconds(4),
            null
        ))
            .extracting(MensajeObservado::lamport)
            .containsExactly(2L, 3L, 4L);
    }

    @Test
    void combinaFiltros() {
        registro.registrar(mensaje(1, "p1"));
        registro.registrar(mensaje(2, "p2"));
        registro.registrar(mensaje(3, "p1"));

        assertThat(registro.filtrar(
            inicio.plusSeconds(2),
            inicio.plusSeconds(4),
            "p1"
        ))
            .extracting(MensajeObservado::lamport)
            .containsExactly(3L);
    }

    @Test
    void copiaNoCambiaAlRegistrarOtroMensaje() {
        registro.registrar(mensaje(1, "p1"));

        var copia = registro.listar();

        registro.registrar(mensaje(2, "p2"));

        assertThat(copia).hasSize(1);
        assertThat(registro.listar()).hasSize(2);
    }

    @Test
    void conservaLosCamposOriginales() {
        var observado = mensaje(42, "pedido-a");

        assertThat(observado.lamport()).isEqualTo(42);
        assertThat(observado.fechaHora()).isEqualTo(inicio);
        assertThat(observado.recibidoEn())
            .isEqualTo(inicio.plusSeconds(42));
        assertThat(observado.origen()).isEqualTo("pedidos-1");
        assertThat(observado.destino()).isEqualTo("pedidos-2");
        assertThat(observado.version()).isEqualTo(1);
        assertThat(observado.correlacion())
            .isEqualTo("pedido-a");
    }

    @Test
    void admiteEscriturasConcurrentes() throws Exception {
        var ejecutor = Executors.newFixedThreadPool(10);
        var tareas = new ArrayList<Future<?>>();

        try {
            for (int hilo = 0; hilo < 10; hilo++) {
                final int indice = hilo;

                tareas.add(ejecutor.submit(() -> {
                    for (int i = 0; i < 1000; i++) {
                        registro.registrar(
                            mensaje(indice * 1000L + i, "p1")
                        );
                    }
                }));
            }

            for (var tarea : tareas) {
                tarea.get(10, TimeUnit.SECONDS);
            }

            assertThat(registro.cantidad()).isEqualTo(10_000);

            assertThat(registro.listar())
                .extracting(MensajeObservado::id)
                .doesNotHaveDuplicates();

        } finally {
            ejecutor.shutdownNow();
        }
    }
}
