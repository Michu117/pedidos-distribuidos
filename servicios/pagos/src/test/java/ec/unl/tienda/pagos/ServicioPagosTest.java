package ec.unl.tienda.pagos;

import static org.assertj.core.api.Assertions.assertThat;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/** Pagos con un PostgreSQL real y la tabla de infra/postgres/pagos.sql. Se omite sin Docker. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"PROCESO=pagos", "INTERNAL_TOKEN=token",
        "SESION_CLAVE=clave-de-prueba-de-al-menos-32-caracteres",
        "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p"})
class ServicioPagosTest {

    @Container
    private static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:16-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath("../../infra/postgres/pagos.sql"),
                    "/docker-entrypoint-initdb.d/pagos.sql");

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry propiedades) {
        propiedades.add("DB_URL", BASE::getJdbcUrl);
        propiedades.add("DB_USER", BASE::getUsername);
        propiedades.add("DB_PASS", BASE::getPassword);
    }

    @TestConfiguration
    static class EnMemoria {

        @Bean
        BusEnMemoria.Red red() {
            return new BusEnMemoria.Red();
        }

        @Bean
        BusEnMemoria bus(BusEnMemoria.Red red) {
            return red.nodo("pagos", new RelojProvisional());
        }
    }

    @Autowired
    private BusEnMemoria.Red red;
    @Autowired
    private JdbcClient sql;

    private final BlockingQueue<Mensaje> respuestas = new LinkedBlockingQueue<>();
    private final String pedido = UUID.randomUUID().toString();
    private String nodo;
    private BusEnMemoria pedidos;

    @BeforeEach
    void conectar() {
        nodo = "pedidos-" + pedido;
        pedidos = red.nodo(nodo, new RelojProvisional());
        for (String tipo : new String[] {Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO, Tipos.PAGO_REEMBOLSADO}) {
            pedidos.escuchar(tipo, respuestas::add);
        }
    }

    @AfterEach
    void cerrar() {
        pedidos.close();
    }

    private Mensaje autorizar(String metodo, Object monto) throws InterruptedException {
        pedidos.enviarNegocio("pagos", Tipos.PAGO_AUTORIZAR, pedido, Map.of("monto", monto, "metodo", metodo));
        return respuestas.poll(5, TimeUnit.SECONDS);
    }

    private Mensaje reembolsar(String pagoId) throws InterruptedException {
        pedidos.enviarNegocio("pagos", Tipos.PAGO_REEMBOLSAR, pedido, Map.of("pagoId", pagoId));
        return respuestas.poll(1, TimeUnit.SECONDS);
    }

    private String fila() {
        return sql.sql("SELECT string_agg(monto || ' ' || estado, ',') FROM pagos WHERE pedido_id = ?")
                .param(pedido).query(String.class).single();
    }

    @Test
    void tarjetaOkCobraElMontoExacto() throws Exception {
        Mensaje m = autorizar("tarjeta-ok", new BigDecimal("20.50"));
        assertThat(m.tipo()).isEqualTo("PAGO_AUTORIZADO");
        assertThat(m.correlacion()).isEqualTo(pedido);
        assertThat(m.datos().path("pagoId").asText()).isNotBlank();
        assertThat(m.datos().path("montoCobrado").decimalValue()).isEqualByComparingTo("20.50");
        assertThat(fila()).isEqualTo("20.50 AUTORIZADO");
    }

    @Test
    void tarjetaRechazadaNoCobra() throws Exception {
        Mensaje m = autorizar("tarjeta-rechazada", 20);
        assertThat(m.tipo()).isEqualTo("PAGO_RECHAZADO");
        assertThat(m.datos().path("motivo").asText()).isNotBlank();
        assertThat(fila()).isEqualTo("0.00 RECHAZADO");
    }

    @Test
    void tarjetaDescuadreCobraUnoDeMenos() throws Exception {
        Mensaje m = autorizar("tarjeta-descuadre", new BigDecimal("20.00"));
        assertThat(m.tipo()).isEqualTo("PAGO_AUTORIZADO");
        assertThat(m.datos().path("montoCobrado").decimalValue()).isEqualByComparingTo("19.00");
    }

    @Test
    void unMetodoDesconocidoSeRechaza() throws Exception {
        assertThat(autorizar("efectivo", 20).tipo()).isEqualTo("PAGO_RECHAZADO");
    }

    @Test
    void unMontoInvalidoSeRechaza() throws Exception {
        assertThat(autorizar("tarjeta-ok", -5).tipo()).isEqualTo("PAGO_RECHAZADO");
    }

    @Test
    void autorizarDosVecesDevuelveElMismoPago() throws Exception {
        Mensaje primero = autorizar("tarjeta-ok", new BigDecimal("20.00"));
        Mensaje segundo = autorizar("tarjeta-ok", new BigDecimal("20.00"));
        assertThat(segundo.datos()).isEqualTo(primero.datos());
        assertThat(fila()).isEqualTo("20.00 AUTORIZADO");
    }

    @Test
    void reembolsarDosVecesRespondeLoMismo() throws Exception {
        String pagoId = autorizar("tarjeta-ok", 20).datos().path("pagoId").asText();
        for (int i = 0; i < 2; i++) {
            Mensaje m = reembolsar(pagoId);
            assertThat(m.tipo()).isEqualTo("PAGO_REEMBOLSADO");
            assertThat(m.datos().path("pagoId").asText()).isEqualTo(pagoId);
        }
        assertThat(fila()).isEqualTo("20.00 REEMBOLSADO");
        // Un PAGO_AUTORIZAR atrasado no vuelve a cobrar
        autorizar("tarjeta-ok", 20);
        assertThat(fila()).isEqualTo("20.00 REEMBOLSADO");
    }

    @Test
    void noDiceQueReembolsoUnPagoQueNoExiste() throws Exception {
        autorizar("tarjeta-ok", 20);
        assertThat(reembolsar(UUID.randomUUID().toString())).isNull();
        assertThat(fila()).isEqualTo("20.00 AUTORIZADO");
    }
}
