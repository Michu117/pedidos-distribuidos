package ec.unl.tienda.comun.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BusEnMemoriaTest {

    private final BusEnMemoria.Red red = new BusEnMemoria.Red();
    private final RelojProvisional relojUno = new RelojProvisional();
    private final RelojProvisional relojDos = new RelojProvisional();
    private final BlockingQueue<Mensaje> recibidos = new LinkedBlockingQueue<>();
    private BusEnMemoria uno;
    private BusEnMemoria dos;

    @BeforeEach
    void conectar() {
        uno = red.nodo("pedidos-1", relojUno);
        dos = red.nodo("pedidos-2", relojDos);
        for (String tipo : List.of(Tipos.PAGO_AUTORIZAR, Tipos.RA_REQUEST, Tipos.LATIDO, Tipos.CTRL_RED)) {
            dos.escuchar(tipo, recibidos::add);
        }
    }

    @AfterEach
    void cerrar() {
        red.close();
    }

    private Mensaje siguiente() throws InterruptedException {
        return recibidos.poll(2, TimeUnit.SECONDS);
    }

    private void nadaLlega() throws InterruptedException {
        assertThat(recibidos.poll(150, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void unMensajeLlegaCompleto() throws Exception {
        uno.enviarNegocio("pedidos-2", Tipos.PAGO_AUTORIZAR, "pedido-1",
                Map.of("monto", new BigDecimal("10.00"), "metodo", "tarjeta-ok"));

        Mensaje m = siguiente();
        assertThat(m.id()).isNotNull();
        assertThat(m.tipo()).isEqualTo("PAGO_AUTORIZAR");
        assertThat(m.version()).isEqualTo(1);
        assertThat(m.origen()).isEqualTo("pedidos-1");
        assertThat(m.destino()).isEqualTo("pedidos-2");
        assertThat(m.lamport()).isEqualTo(1);
        assertThat(m.fechaHora()).isNotNull();
        assertThat(m.correlacion()).isEqualTo("pedido-1");
        // El dinero conserva sus dos decimales
        assertThat(m.datos().get("monto").decimalValue()).isEqualTo(new BigDecimal("10.00"));
        assertThat(m.datos().get("metodo").asText()).isEqualTo("tarjeta-ok");
    }

    @Test
    void laMarcaSubeAlEnviarYAlRecibir() throws Exception {
        uno.enviarNodo("pedidos-2", Tipos.RA_REQUEST, null, null);
        assertThat(siguiente().lamport()).isEqualTo(1);
        assertThat(relojUno.actual()).isEqualTo(1);
        assertThat(relojDos.actual()).isEqualTo(1);
    }

    @Test
    void latidoNoSubeLaMarcaYLlegaATodosLosPedidos() throws Exception {
        relojUno.evento();
        uno.enviarNodo("pedidos-todos", Tipos.LATIDO, null, Map.of("coordinador", 4));

        assertThat(siguiente().lamport()).isEqualTo(1);
        assertThat(relojUno.actual()).isEqualTo(1);
        assertThat(relojDos.actual()).isZero();
    }

    @Test
    void controlLlevaMarcaCeroYNoMueveElReloj() throws Exception {
        BusEnMemoria monitor = red.nodo("monitor", new RelojProvisional());
        monitor.enviarNodo("pedidos-2", Tipos.CTRL_RED, null, Map.of("perdida", 1, "retrasoMs", 0));

        assertThat(siguiente().lamport()).isZero();
        assertThat(relojDos.actual()).isZero();
        assertThat(red.mensajes()).isEmpty();

        dos.enviarNodo("pedidos-1", Tipos.BULLY_OK, null, null);
        assertThat(red.trazas(Trazas.MENSAJE_PERDIDO)).hasSize(1);
    }

    @Test
    void conPerdidaTotalNoLlegaNingunMensajeDeLosAlgoritmos() throws Exception {
        uno.fallos().configurar(1, 0);
        for (int i = 0; i < 20; i++) {
            uno.enviarNodo("pedidos-2", Tipos.RA_REQUEST, null, null);
        }
        nadaLlega();
        assertThat(red.trazas(Trazas.MENSAJE_PERDIDO)).hasSize(20)
                .allSatisfy(t -> assertThat(t.datos().path("detalle").path("destino").asText()).isEqualTo("pedidos-2"));

        // Los latidos y la compra no se pierden
        uno.enviarNodo("pedidos-todos", Tipos.LATIDO, null, null);
        assertThat(siguiente().tipo()).isEqualTo("LATIDO");
        uno.enviarNegocio("pedidos-2", Tipos.PAGO_AUTORIZAR, null, null);
        assertThat(siguiente().tipo()).isEqualTo("PAGO_AUTORIZAR");
    }

    @Test
    void laPerdidaParcialUsaElAzarIndicado() throws Exception {
        double[] valores = {0.1, 0.5};
        int[] i = {0};
        BusEnMemoria tres = red.nodo("pedidos-3", new RelojProvisional(), new FallosDeRed(() -> valores[i[0]++]));
        tres.fallos().configurar(0.2, 0);
        tres.enviarNodo("pedidos-2", Tipos.RA_REQUEST, "se pierde", null);
        tres.enviarNodo("pedidos-2", Tipos.RA_REQUEST, "llega", null);
        assertThat(siguiente().correlacion()).isEqualTo("llega");
        nadaLlega();
    }

    @Test
    void elRetrasoConservaElOrden() throws Exception {
        uno.fallos().configurar(0, 100);
        long inicio = System.nanoTime();
        uno.enviarNodo("pedidos-2", Tipos.RA_REQUEST, "a", null);
        uno.enviarNodo("pedidos-2", Tipos.RA_REQUEST, "b", null);
        assertThat(siguiente().correlacion()).isEqualTo("a");
        assertThat(System.nanoTime() - inicio).isGreaterThanOrEqualTo(95_000_000L);
        assertThat(siguiente().correlacion()).isEqualTo("b");
    }

    @Test
    void alCaerPierdeLosMensajesDeNodosYConservaLosDeNegocio() throws Exception {
        red.caer("pedidos-2");
        uno.enviarNodo("pedidos-2", Tipos.RA_REQUEST, null, null);
        uno.enviarNegocio("pedidos-2", Tipos.PAGO_AUTORIZAR, null, null);
        dos.enviarNodo("pedidos-1", Tipos.RA_REPLY, null, null);
        nadaLlega();
        assertThat(red.mensajes(Tipos.RA_REPLY)).isEmpty();

        red.volver("pedidos-2");
        assertThat(siguiente().tipo()).isEqualTo("PAGO_AUTORIZAR");
        nadaLlega();
    }

    @Test
    void unProcesoReiniciadoHeredaLaColaDeNegocio() throws Exception {
        red.caer("pedidos-2");
        uno.enviarNegocio("pedidos-2", Tipos.PAGO_AUTORIZAR, "pendiente", null);
        BlockingQueue<Mensaje> delNuevo = new LinkedBlockingQueue<>();
        red.reiniciar("pedidos-2", new RelojProvisional(),
                bus -> bus.escuchar(Tipos.PAGO_AUTORIZAR, delNuevo::add));
        assertThat(delNuevo.poll(2, TimeUnit.SECONDS).correlacion()).isEqualTo("pendiente");
        nadaLlega();
    }

    @Test
    void unaAccionQueFallaNoDetieneAlNodo() throws Exception {
        dos.escuchar(Tipos.PAGO_RECHAZADO, m -> {
            throw new IllegalStateException("fallo de prueba");
        });
        uno.enviarNegocio("pedidos-2", Tipos.PAGO_RECHAZADO, null, null);
        uno.enviarNegocio("pedidos-2", Tipos.PAGO_AUTORIZAR, null, null);
        assertThat(siguiente().tipo()).isEqualTo("PAGO_AUTORIZAR");
    }

    @Test
    void rechazaFallosFueraDeRango() {
        assertThatThrownBy(() -> uno.fallos().configurar(1.5, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> uno.fallos().configurar(0, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
