package ec.unl.tienda.monitor;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.comun.bus.MensajeJson;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EstadoNodosTest {

    private final EstadoNodos estados = new EstadoNodos();

    private MensajeObservado mensaje(
            String origen,
            String tipo,
            long marca,
            Object datos) {

        Instant ahora = Instant.now();

        return MensajeObservado.desde(
            new Mensaje(
                UUID.randomUUID(),
                tipo,
                1,
                origen,
                "monitor",
                marca,
                ahora,
                null,
                MensajeJson.arbol(datos)
            ),
            ahora
        );
    }

    private EstadoNodos.Nodo nodo(String proceso) {
        return estados.listar().stream()
            .filter(n -> n.proceso().equals(proceso))
            .findFirst()
            .orElseThrow();
    }

    private void traza(String evento, Object detalle) {
        estados.observar(
            mensaje(
                "pedidos-1",
                Tipos.TRAZA,
                20,
                Map.of(
                    "evento", evento,
                    "detalle", detalle
                )
            )
        );
    }

    @Test
    void inicializaLosDiezProcesos() {
        assertThat(estados.listar()).hasSize(10);

        assertThat(estados.listar())
            .extracting(EstadoNodos.Nodo::estado)
            .containsOnly("desconocido");
    }

    @Test
    void latidoActualizaEstadoRelojYCoordinador() {
        estados.observar(
            mensaje(
                "pedidos-2",
                Tipos.LATIDO,
                15,
                Map.of("coordinador", 4)
            )
        );

        var nodo = nodo("pedidos-2");

        assertThat(nodo.estado()).isEqualTo("vivo");
        assertThat(nodo.reloj()).isEqualTo(15);
        assertThat(nodo.coordinador()).isEqualTo(4);
    }

    @Test
    void mensajeRetrasadoNoReduceRelojObservado() {
        estados.observar(
            mensaje("pedidos-1", Tipos.RA_REQUEST, 50, Map.of())
        );

        estados.observar(
            mensaje("pedidos-1", Tipos.RA_REQUEST, 10, Map.of())
        );

        assertThat(nodo("pedidos-1").reloj())
            .isEqualTo(50);
    }

    @Test
    void trazaMarcaNodoCaido() {
        traza(Trazas.NODO_CAIDO, Map.of("nodo", 4));

        assertThat(nodo("pedidos-4").estado())
            .isEqualTo("caido");
    }

    @Test
    void trazaMarcaNodoRecuperado() {
        traza(Trazas.NODO_CAIDO, Map.of("nodo", 4));
        traza(Trazas.NODO_VUELVE, Map.of("nodo", 4));

        assertThat(nodo("pedidos-4").estado())
            .isEqualTo("vivo");
    }

    @Test
    void latidoMarcaNodoRecuperado() {
        traza(Trazas.NODO_CAIDO, Map.of("nodo", 4));

        estados.observar(
            mensaje(
                "pedidos-4",
                Tipos.LATIDO,
                30,
                Map.of("coordinador", 4)
            )
        );

        assertThat(nodo("pedidos-4").estado())
            .isEqualTo("vivo");
    }

    @Test
    void trazaActualizaCoordinadorConocido() {
        traza(
            Trazas.COORDINADOR,
            Map.of("coordinador", 3, "eleccionMs", 120)
        );

        assertThat(nodo("pedidos-1").coordinador())
            .isEqualTo(3);
    }

    @Test
    void anuncioBullyIdentificaCoordinador() {
        estados.observar(
            mensaje(
                "pedidos-3",
                Tipos.BULLY_COORDINATOR,
                40,
                Map.of()
            )
        );

        assertThat(nodo("pedidos-3").coordinador())
            .isEqualTo(3);
    }

    @Test
    void actividadDeInventarioActualizaSuReloj() {
        estados.observar(
            mensaje(
                "inventario",
                Tipos.TRAZA,
                25,
                Map.of()
            )
        );

        var nodo = nodo("inventario");

        assertThat(nodo.estado()).isEqualTo("vivo");
        assertThat(nodo.reloj()).isEqualTo(25);
        assertThat(nodo.coordinador()).isNull();
    }

    @Test
    void ignoraProcesosDesconocidos() {
        estados.observar(
            mensaje("externo", Tipos.LATIDO, 99, Map.of())
        );

        assertThat(estados.listar()).hasSize(10);
    }

    @Test
    void mensajeRetrasadoNoReactivaNodoCaido() {
        estados.observar(
            mensaje(
                "pedidos-4",
                Tipos.RA_REQUEST,
                50,
                Map.of()
            )
        );

        traza(Trazas.NODO_CAIDO, Map.of("nodo", 4));

        estados.observar(
            mensaje(
                "pedidos-4",
                Tipos.RA_REQUEST,
                10,
                Map.of()
            )
        );

        assertThat(nodo("pedidos-4").estado())
            .isEqualTo("caido");

        assertThat(nodo("pedidos-4").reloj())
            .isEqualTo(50);
    }

    @Test
    void mensajeOrdinarioNoSustituyeSenalRecuperacion() {
        traza(Trazas.NODO_CAIDO, Map.of("nodo", 4));

        estados.observar(
            mensaje(
                "pedidos-4",
                Tipos.RA_REQUEST,
                100,
                Map.of()
            )
        );

        assertThat(nodo("pedidos-4").estado())
            .isEqualTo("caido");

        traza(Trazas.NODO_VUELVE, Map.of("nodo", 4));

        assertThat(nodo("pedidos-4").estado())
            .isEqualTo("vivo");
    }
}
