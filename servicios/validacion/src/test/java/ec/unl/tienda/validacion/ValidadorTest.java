package ec.unl.tienda.validacion;

import static org.assertj.core.api.Assertions.assertThat;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojDePrueba;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Los cuatro validadores hablando entre si por BusEnMemoria. */
@Disabled("Quitar cuando Fabricio escriba GeneralesBizantinos")
class ValidadorTest {

    private static final Duration RONDA = Duration.ofMillis(300);

    private final BusEnMemoria.Red red = new BusEnMemoria.Red();
    private final RelojDePrueba reloj = new RelojDePrueba();
    private final List<Validador> validadores = new ArrayList<>();
    private final List<Traidor> traidores = new ArrayList<>();
    private final BlockingQueue<Mensaje> decididas = new LinkedBlockingQueue<>();
    private BusEnMemoria pedidos;

    @BeforeEach
    void conectar() {
        pedidos = red.nodo("pedidos-1", reloj);
        pedidos.escuchar(Tipos.VALIDACION_DECIDIDA, decididas::add);
        for (int i = 1; i <= 4; i++) {
            Traidor traidor = new Traidor(false);
            traidores.add(traidor);
            validadores.add(new Validador(red.nodo("validacion-" + i, reloj), i, traidor, RONDA));
        }
    }

    @AfterEach
    void cerrar() {
        validadores.forEach(Validador::close);
        red.close();
    }

    private void solicitar(String pedido, boolean correcto, int... validadores) {
        Map<String, Object> datos = Map.of(
                "items", List.of(Map.of("productoId", 7, "cantidad", 2, "precioUnitario", new BigDecimal("10.00"))),
                "total", new BigDecimal("20.00"), "montoCobrado", new BigDecimal(correcto ? "20.00" : "19.00"));
        for (int i : validadores) {
            pedidos.enviarNodo("validacion-" + i, Tipos.VALIDACION_SOLICITAR, pedido, datos);
        }
    }

    private List<Mensaje> esperarDecisiones(int cuantas) throws InterruptedException {
        List<Mensaje> llegadas = new ArrayList<>();
        while (llegadas.size() < cuantas) {
            Mensaje m = decididas.poll(5, TimeUnit.SECONDS);
            assertThat(m).as("llegaron %d de %d decisiones", llegadas.size(), cuantas).isNotNull();
            llegadas.add(m);
        }
        return llegadas;
    }

    private static List<String> decisiones(List<Mensaje> mensajes, int traidor) {
        return mensajes.stream().filter(m -> !m.origen().equals("validacion-" + traidor))
                .map(m -> m.datos().path("decision").asText()).toList();
    }

    private long mensajesOm(String pedido) {
        return red.mensajes().stream().filter(m -> m.tipo().startsWith("OM_") && pedido.equals(m.correlacion())).count();
    }

    @Test
    void sinTraidorLosCuatroApruebanCon36Mensajes() throws Exception {
        solicitar("p1", true, 1, 2, 3, 4);
        assertThat(decisiones(esperarDecisiones(4), 0)).containsOnly("APROBAR");
        assertThat(red.mensajes(Tipos.OM_VALOR)).hasSize(12);
        assertThat(red.mensajes(Tipos.OM_REENVIO)).hasSize(24);
    }

    @ParameterizedTest(name = "traidor {0}, pedido correcto: {1}")
    @CsvSource({"1,true", "2,true", "3,true", "4,true", "1,false", "2,false", "3,false", "4,false"})
    void conUnTraidorLosLealesDecidenIgualYAciertan(int traidor, boolean correcto) throws Exception {
        red.nodo("monitor", reloj).enviarNodo("validacion-" + traidor, Tipos.CTRL_TRAIDOR, null, Map.of("activo", true));
        for (int i = 0; i < 200 && !traidores.get(traidor - 1).activo(); i++) {
            Thread.sleep(5);
        }
        assertThat(traidores.get(traidor - 1).activo()).isTrue();

        solicitar("p1", correcto, 1, 2, 3, 4);
        assertThat(decisiones(esperarDecisiones(4), traidor)).hasSize(3)
                .containsOnly(correcto ? "APROBAR" : "RECHAZAR");
        assertThat(mensajesOm("p1")).isEqualTo(36);
    }

    @Test
    void unMontoCobradoDistintoTerminaEnRechazar() throws Exception {
        solicitar("p1", false, 1, 2, 3, 4);
        assertThat(decisiones(esperarDecisiones(4), 0)).containsOnly("RECHAZAR");
    }

    @Test
    void conUnValidadorApagadoDecidenLosOtrosTres() throws Exception {
        red.caer("validacion-4");
        long inicio = System.nanoTime();
        solicitar("p1", true, 1, 2, 3, 4);
        assertThat(decisiones(esperarDecisiones(3), 0)).containsOnly("APROBAR");
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).as("esperan las dos rondas")
                .isGreaterThanOrEqualTo(RONDA.multipliedBy(2).minusMillis(20));
    }

    /**
     * Con perdida no se puede exigir acuerdo: OM(1) supone que los mensajes llegan. Si se exige que
     * nadie se quede esperando y que un pedido incorrecto nunca se apruebe.
     */
    @Test
    void conVeintePorCientoDePerdidaTodosDecidenATiempo() throws Exception {
        BusEnMemoria monitor = red.nodo("monitor", reloj);
        for (int i = 1; i <= 4; i++) {
            monitor.enviarNodo("validacion-" + i, Tipos.CTRL_RED, null,
                    Map.of("perdida", 0.2, "retrasoMs", 0));
        }
        Thread.sleep(200);
        for (int i = 0; i < 10; i++) {
            solicitar("malo-" + i, false, 1, 2, 3, 4);
        }
        assertThat(decisiones(esperarDecisiones(40), 0)).containsOnly("RECHAZAR");
        assertThat(red.trazas("MENSAJE_PERDIDO")).isNotEmpty();
    }

    @Test
    void dosPedidosALaVezNoMezclanSusVotos() throws Exception {
        solicitar("bueno", true, 1, 2, 3, 4);
        solicitar("malo", false, 1, 2, 3, 4);
        List<Mensaje> todas = esperarDecisiones(8);
        assertThat(todas).filteredOn(m -> m.correlacion().equals("bueno")).hasSize(4)
                .allSatisfy(m -> assertThat(m.datos().path("decision").asText()).isEqualTo("APROBAR"));
        assertThat(todas).filteredOn(m -> m.correlacion().equals("malo")).hasSize(4)
                .allSatisfy(m -> assertThat(m.datos().path("decision").asText()).isEqualTo("RECHAZAR"));
        assertThat(mensajesOm("bueno")).isEqualTo(36);
        assertThat(mensajesOm("malo")).isEqualTo(36);
    }

    @Test
    void losMensajesQueLleganAntesQueLaSolicitudSeGuardan() throws Exception {
        solicitar("p1", true, 1, 2, 3);
        Thread.sleep(100); // el 4 ya tiene los valores de los otros tres
        solicitar("p1", true, 4);
        assertThat(decisiones(esperarDecisiones(4), 0)).containsOnly("APROBAR");
        assertThat(mensajesOm("p1")).isEqualTo(36);
    }

    @Test
    void unaSolicitudRepetidaRecibeLaMismaRespuestaSinMasMensajes() throws Exception {
        solicitar("p1", true, 1, 2, 3, 4);
        esperarDecisiones(4);
        BlockingQueue<Mensaje> delOtro = new LinkedBlockingQueue<>();
        BusEnMemoria otro = red.nodo("pedidos-2", reloj);
        otro.escuchar(Tipos.VALIDACION_DECIDIDA, delOtro::add);
        otro.enviarNodo("validacion-1", Tipos.VALIDACION_SOLICITAR, "p1", Map.of());
        assertThat(delOtro.poll(2, TimeUnit.SECONDS).datos().path("decision").asText()).isEqualTo("APROBAR");
        assertThat(mensajesOm("p1")).isEqualTo(36);
    }

    @Test
    void publicaLosVotosYLaDecisionConSusCampos() throws Exception {
        solicitar("p1", true, 1, 2, 3, 4);
        esperarDecisiones(4);
        assertThat(red.trazas("VOTO")).as("el propio y los tres acordados, en cada validador").hasSize(16);
        assertThat(red.trazas("DECISION")).hasSize(4).allSatisfy(t -> {
            assertThat(t.correlacion()).isEqualTo("p1");
            assertThat(t.datos().path("detalle").path("votos")).hasSize(4);
            assertThat(t.datos().path("detalle").path("duracionMs").isNumber()).isTrue();
        });
    }
}
