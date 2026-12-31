package ec.unl.tienda.monitor;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.MensajeJson;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ExportadorCsvTest {

    private final ExportadorCsv exportador =
        new ExportadorCsv();

    private MensajeObservado mensaje(
            long marca, String correlacion, Object datos) {

        return MensajeObservado.desde(
            new Mensaje(
                UUID.randomUUID(),
                Tipos.RA_REQUEST,
                1,
                "pedidos-1",
                "pedidos-2",
                marca,
                Instant.parse("2026-12-30T18:00:00Z"),
                correlacion,
                MensajeJson.arbol(datos)
            ),
            Instant.parse("2026-12-30T18:00:01Z")
        );
    }

    @Test
    void exportacionVaciaConservaCabecera() {
        assertThat(exportador.exportar(List.of()))
            .isEqualTo(
                "recibidoEn,id,tipo,origen,destino,lamport,"
                + "fechaHora,correlacion,datos\r\n"
            );
    }

    @Test
    void conservaMarcasYFechasOriginales() {
        var mensaje = mensaje(42, "pedido-a", Map.of());

        String csv = exportador.exportar(List.of(mensaje));

        assertThat(csv).contains(
            "2026-12-30T18:00:01Z,"
            + mensaje.id()
            + ",RA_REQUEST,pedidos-1,pedidos-2,42,"
            + "2026-12-30T18:00:00Z,pedido-a,{}"
        );
    }

    @Test
    void escapaComillasDelJson() {
        var mensaje = mensaje(
            10, "p1", Map.of("recurso", "inventario")
        );

        assertThat(exportador.exportar(List.of(mensaje)))
            .contains("\"{\"\"recurso\"\":\"\"inventario\"\"}\"");
    }

    @Test
    void escapaCorrelacionesConComas() {
        var mensaje = mensaje(
            10, "pedido,a", Map.of()
        );

        assertThat(exportador.exportar(List.of(mensaje)))
            .contains(",\"pedido,a\",");
    }

    @Test
    void admiteCorrelacionNula() {
        var mensaje = mensaje(10, null, Map.of());

        assertThat(exportador.exportar(List.of(mensaje)))
            .contains(",2026-12-30T18:00:00Z,,{}");
    }

    @Test
    void conservaOrdenDeLlegada() {
        var primero = mensaje(30, "primero", Map.of());
        var segundo = mensaje(10, "segundo", Map.of());

        String csv = exportador.exportar(
            List.of(primero, segundo)
        );

        assertThat(csv.lines().toList()).hasSize(3);

        assertThat(csv.indexOf(primero.id().toString()))
            .isLessThan(csv.indexOf(segundo.id().toString()));
    }

    @Test
    void exportaSoloLosMensajesFiltrados() {
        var registro = new RegistroMensajes();

        registro.registrar(mensaje(1, "p1", Map.of()));
        registro.registrar(mensaje(2, "p2", Map.of()));
        registro.registrar(mensaje(3, "p1", Map.of()));

        String csv = exportador.exportar(
            registro.filtrar(null, null, "p1")
        );

        assertThat(csv.lines().toList()).hasSize(3);
        assertThat(csv).doesNotContain(",p2,");
    }
}
