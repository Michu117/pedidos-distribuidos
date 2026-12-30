package ec.unl.tienda.comun.simulado;

import static org.assertj.core.api.Assertions.assertThat;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojDePrueba;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Una compra pasa por Inventario, Pagos y Validacion simulados, y termina. */
class CompraSimuladaTest {

    private final BusEnMemoria.Red red = new BusEnMemoria.Red();
    private final RelojDePrueba reloj = new RelojDePrueba();
    private PedidosSimulado pedidos;

    @BeforeEach
    void conectar() {
        pedidos = new PedidosSimulado(red.nodo("pedidos-1", reloj), 1);
        new InventarioSimulado(red.nodo("inventario", reloj));
    }

    @AfterEach
    void cerrar() {
        red.close();
    }

    private void validadores() {
        IntStream.rangeClosed(1, 4).forEach(i -> new ValidacionSimulada(red.nodo("validacion-" + i, reloj)));
    }

    private String comprar() throws Exception {
        return pedidos.comprar(List.of(new PedidosSimulado.Item(7, 2), new PedidosSimulado.Item(3, 1)), "tarjeta-ok")
                .fin().get(10, TimeUnit.SECONDS);
    }

    private List<String> tiposDe(String origen, String destino) {
        return red.mensajes().stream()
                .filter(m -> m.origen().equals(origen) && m.destino().equals(destino)).map(Mensaje::tipo).toList();
    }

    @Test
    void unaCompraRecorreLosServiciosYTermina() throws Exception {
        new PagosSimulado(red.nodo("pagos", reloj));
        validadores();

        assertThat(comprar()).isEqualTo("CONFIRMADO");

        // Los productos van en orden de id: primero el 3 y luego el 7
        assertThat(tiposDe("pedidos-1", "inventario")).containsExactly(
                "INVENTARIO_CONSULTAR", "INVENTARIO_RESERVAR", "INVENTARIO_CONSULTAR", "INVENTARIO_RESERVAR",
                "INVENTARIO_CONFIRMAR");
        assertThat(red.mensajes(Tipos.INVENTARIO_CONSULTAR)).extracting(m -> m.datos().path("productoId").asLong())
                .containsExactly(3L, 7L);
        assertThat(red.mensajes(Tipos.PAGO_AUTORIZAR).getFirst().datos().path("monto").decimalValue())
                .isEqualTo(new BigDecimal("30.00"));
        assertThat(red.mensajes(Tipos.VALIDACION_SOLICITAR)).hasSize(4);
        assertThat(red.trazas("ESTADO_PEDIDO")).extracting(m -> m.datos().path("detalle").path("estado").asText())
                .containsExactly("RECIBIDO", "STOCK_RESERVADO", "PAGO_AUTORIZADO", "VALIDADO", "CONFIRMADO");
    }

    @Test
    void publicaUnEjemploDeCadaTrazaConSusCampos() throws Exception {
        new PagosSimulado(red.nodo("pagos", reloj));
        validadores();
        comprar();
        for (int i = 0; i < 100 && red.trazas("MENSAJE_PERDIDO").isEmpty(); i++) {
            Thread.sleep(10);
        }

        Map.of("ESTADO_PEDIDO", List.of("estado", "nodo", "totalMs", "retomado"),
                "PIDE_SC", List.of("recurso", "tsSolicitud"),
                "ENTRA_SC", List.of("recurso", "tsSolicitud", "esperaMs"),
                "SALE_SC", List.of("recurso", "tsSolicitud"),
                "NODO_CAIDO", List.of("nodo"),
                "NODO_VUELVE", List.of("nodo"),
                "COORDINADOR", List.of("coordinador", "eleccionMs"),
                "VOTO", List.of("general", "valor", "ronda", "traidor"),
                "DECISION", List.of("decision", "votos", "duracionMs"),
                "MENSAJE_PERDIDO", List.of("tipo", "destino")
        ).forEach((evento, campos) -> {
            assertThat(red.trazas(evento)).as(evento).isNotEmpty();
            assertThat(red.trazas(evento).getFirst().datos().path("detalle").fieldNames()).toIterable()
                    .as(evento).containsExactlyElementsOf(campos);
        });
    }

    @Test
    void siElPagoSeRechazaDevuelveElStock() throws Exception {
        BusEnMemoria pagos = red.nodo("pagos", reloj);
        pagos.escuchar(Tipos.PAGO_AUTORIZAR, m -> pagos.enviarNegocio(m.origen(), Tipos.PAGO_RECHAZADO,
                m.correlacion(), Map.of("motivo", "sin fondos")));

        assertThat(comprar()).isEqualTo("RECHAZADO");
        assertThat(red.mensajes(Tipos.INVENTARIO_LIBERAR)).hasSize(2);
        assertThat(red.mensajes(Tipos.PAGO_REEMBOLSAR)).isEmpty();
    }

    @Test
    void siLaValidacionRechazaDevuelveStockYDinero() throws Exception {
        new PagosSimulado(red.nodo("pagos", reloj));
        IntStream.rangeClosed(1, 4).forEach(i -> {
            BusEnMemoria validador = red.nodo("validacion-" + i, reloj);
            validador.escuchar(Tipos.VALIDACION_SOLICITAR, m -> validador.enviarNegocio(m.origen(),
                    Tipos.VALIDACION_DECIDIDA, m.correlacion(), Map.of("decision", Tipos.RECHAZAR, "votos", Map.of())));
        });

        assertThat(comprar()).isEqualTo("RECHAZADO");
        assertThat(red.mensajes(Tipos.INVENTARIO_LIBERAR)).hasSize(2);
        assertThat(red.mensajes(Tipos.PAGO_REEMBOLSADO)).hasSize(1);
    }
}
