package ec.unl.tienda.pedidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import ec.unl.tienda.comun.web.FirmaSesion;
import ec.unl.tienda.comun.web.Usuario;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/**
 * El nodo 1 de Pedidos con PostgreSQL y Redis reales, Bully y Ricart-Agrawala. No hay mas nodos, asi
 * que a los pocos ms los da por caidos y coordina. Se omite sin Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"PROCESO=pedidos-1", "NODO_ID=1", "NODOS_PEDIDOS=1,2,3,4", "MUTEX_MODE=ricart",
        "INTERNAL_TOKEN=token",
        "SESION_CLAVE=clave-de-prueba-de-al-menos-32-caracteres", "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p",
        "LATIDO_MS=50", "CAIDA_MS=200", "INGRESO_MS=300", "ESPERA_OK_MS=100", "ESPERA_COORDINATOR_MS=200"})
@AutoConfigureMockMvc
class PedidosTest {

    @Container
    private static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:16-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath("../../infra/postgres/pedidos.sql"),
                    "/docker-entrypoint-initdb.d/pedidos.sql");
    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withCommand("redis-server", "--requirepass", "clave").withExposedPorts(6379);

    @DynamicPropertySource
    static void servicios(DynamicPropertyRegistry p) {
        p.add("DB_URL", BASE::getJdbcUrl);
        p.add("DB_USER", BASE::getUsername);
        p.add("DB_PASS", BASE::getPassword);
        p.add("REDIS_HOST", REDIS::getHost);
        p.add("REDIS_PASS", () -> "clave");
        p.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @TestConfiguration
    static class EnMemoria {

        @Bean
        BusEnMemoria.Red red() {
            return new BusEnMemoria.Red();
        }

        @Bean
        ServiciosDePrueba serviciosDePrueba(BusEnMemoria.Red red) {
            return new ServiciosDePrueba(red);
        }

        @Bean
        BusEnMemoria bus(BusEnMemoria.Red red) {
            return red.nodo("pedidos-1", new RelojProvisional());
        }
    }

    @Autowired
    private MockMvc web;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JdbcClient sql;
    @Autowired
    private BusEnMemoria.Red red;
    @Autowired
    private ServiciosDePrueba otros;

    @BeforeEach
    void limpiar() {
        otros.limpiar();
    }

    private static Cookie sesion(String usuario, String rol) {
        return new Cookie("sesion", new FirmaSesion("clave-de-prueba-de-al-menos-32-caracteres")
                .crear(new Usuario(usuario, rol), Instant.now()));
    }

    private static MockHttpServletRequestBuilder compra(String clave, String cuerpo) {
        return post("/api/pedidos").header("X-Internal-Token", "token").cookie(sesion("ana", "cliente")).header("Idempotency-Key", clave)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo);
    }

    private static String cuerpo(int cantidad, String metodo) {
        return "{\"items\":[{\"productoId\":7,\"cantidad\":%d}],\"metodo\":\"%s\"}".formatted(cantidad, metodo);
    }

    private String comprar(String clave, int cantidad, String metodo) throws Exception {
        String respuesta = web.perform(compra(clave, cuerpo(cantidad, metodo))).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(respuesta).path("pedidoId").asText();
    }

    private JsonNode ver(String pedido) throws Exception {
        return json.readTree(web.perform(get("/api/pedidos/" + pedido).header("X-Internal-Token", "token").cookie(sesion("ana", "cliente")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode esperar(String pedido, String estado) throws Exception {
        JsonNode p = ver(pedido);
        for (int i = 0; i < 600 && !p.path("estado").asText().equals(estado); i++) {
            Thread.sleep(50);
            p = ver(pedido);
        }
        assertThat(p.path("estado").asText()).isEqualTo(estado);
        return p;
    }

    private List<Mensaje> estados(String pedido) {
        return red.trazas(Trazas.ESTADO_PEDIDO).stream().filter(m -> pedido.equals(m.correlacion())).toList();
    }

    /** Un pedido que dejo a medias el nodo indicado. */
    private String aMedias(int nodo, String estado, String total) {
        UUID id = UUID.randomUUID();
        sql.sql("""
                INSERT INTO pedidos (id, usuario, clave_idempotencia, estado, nodo_responsable, total, metodo_pago, creado_en, actualizado_en)
                VALUES (?, 'ana', ?, ?, ?, CAST(? AS numeric), 'tarjeta-ok', now(), now())""")
                .params(id, id.toString(), estado, nodo, total).update();
        sql.sql("INSERT INTO pedido_items VALUES (?, 7, 2, 12.50)").param(id).update();
        return id.toString();
    }

    @Test
    void unaCompraPasaPorTodosLosEstados() throws Exception {
        String id = comprar(UUID.randomUUID().toString(), 2, "tarjeta-ok");
        JsonNode p = esperar(id, "CONFIRMADO");
        assertThat(p.path("total").decimalValue()).isEqualByComparingTo("25.00"); // el precio lo da Inventario
        assertThat(p.path("items").get(0).path("precioUnitario").decimalValue()).isEqualByComparingTo("12.50");
        assertThat(p.path("pagoId").asText()).isEqualTo(otros.pagos.get(id));
        assertThat(otros.stock).isEqualTo(8);
        assertThat(estados(id)).extracting(m -> m.datos().path("detalle").path("estado").asText())
                .containsExactly("RECIBIDO", "STOCK_RESERVADO", "PAGO_AUTORIZADO", "VALIDADO", "CONFIRMADO");
        assertThat(otros.cuantos(Tipos.PAGO_AUTORIZAR, id)).isEqualTo(1);
    }

    @Test
    void sinStockSeRechazaSinCobrar() throws Exception {
        JsonNode p = esperar(comprar(UUID.randomUUID().toString(), 11, "tarjeta-ok"), "RECHAZADO");
        assertThat(p.path("motivo").asText()).contains("Sin stock");
        assertThat(otros.stock).isEqualTo(10);
        assertThat(otros.pagos).isEmpty();
    }

    @Test
    void conElPagoRechazadoVuelveElStock() throws Exception {
        JsonNode p = esperar(comprar(UUID.randomUUID().toString(), 2, "tarjeta-rechazada"), "RECHAZADO");
        assertThat(p.path("motivo").asText()).contains("rechazada");
        assertThat(otros.stock).isEqualTo(10);
        assertThat(otros.reembolsos).isEmpty();
    }

    @Test
    void siLosValidadoresRechazanVuelvenElStockYElDinero() throws Exception {
        otros.decision = Tipos.RECHAZAR;
        String id = comprar(UUID.randomUUID().toString(), 2, "tarjeta-ok");
        esperar(id, "RECHAZADO");
        assertThat(otros.stock).isEqualTo(10);
        assertThat(otros.reembolsos).containsExactly(otros.pagos.get(id));
    }

    @Test
    void siPagosNoContestaSeAveriguaSiCobroYSeDevuelve() throws Exception {
        otros.mudos.add(Tipos.PAGO_AUTORIZAR);
        String id = comprar(UUID.randomUUID().toString(), 2, "tarjeta-ok");
        esperar(id, "COMPENSANDO");
        otros.mudos.clear(); // vuelve, y el cobro pedido se hace: no puede quedar sin devolver
        esperar(id, "RECHAZADO");
        assertThat(otros.reembolsos).containsExactly(otros.pagos.get(id));
        assertThat(otros.stock).isEqualTo(10);
    }

    @Test
    void laMismaClaveALaVezCreaUnSoloPedido() throws Exception {
        String clave = UUID.randomUUID().toString();
        try (var hilos = Executors.newFixedThreadPool(8)) {
            Callable<String> tarea = () -> comprar(clave, 1, "tarjeta-ok");
            List<Future<String>> ids = hilos.invokeAll(java.util.Collections.nCopies(8, tarea));
            String primero = ids.getFirst().get();
            for (Future<String> id : ids) {
                assertThat(id.get()).isEqualTo(primero);
            }
            esperar(primero, "CONFIRMADO");
        }
        assertThat(otros.stock).isEqualTo(9);
    }

    @Test
    void elCoordinadorTerminaLosPedidosDeUnNodoCaidoEnCualquierEstado() throws Exception {
        List<String> ids = List.of(aMedias(4, "RECIBIDO", "0"), aMedias(4, "STOCK_RESERVADO", "25.00"),
                aMedias(3, "PAGO_AUTORIZADO", "25.00"), aMedias(2, "VALIDADO", "25.00"));
        for (String id : ids) {
            JsonNode p = esperar(id, "CONFIRMADO");
            assertThat(p.path("nodoResponsable").asInt()).isEqualTo(1);
            assertThat(estados(id)).isNotEmpty().allSatisfy(m ->
                    assertThat(m.datos().path("detalle").path("retomado").asBoolean()).isTrue());
        }
        String compensando = aMedias(4, "COMPENSANDO", "25.00");
        esperar(compensando, "RECHAZADO");
        assertThat(otros.reembolsos).contains(otros.pagos.get(compensando));
    }

    @Test
    void unNodoReiniciadoRetomaLosSuyos() throws Exception {
        esperar(aMedias(1, "STOCK_RESERVADO", "25.00"), "CONFIRMADO");
    }

    @Test
    void siOtroNodoRetomaElPedidoEsteLoDeja() throws Exception {
        otros.mudos.add(Tipos.INVENTARIO_CONFIRMAR);
        String id = comprar(UUID.randomUUID().toString(), 1, "tarjeta-ok");
        esperar(id, "VALIDADO");
        sql.sql("UPDATE pedidos SET nodo_responsable = 99 WHERE id = ?").param(UUID.fromString(id)).update();
        otros.mudos.clear();
        Thread.sleep(6000);
        assertThat(ver(id).path("estado").asText()).isEqualTo("VALIDADO");
    }

    @Test
    void lasPeticionesMalasTienenElFormatoComun() throws Exception {
        for (String malo : List.of("{\"items\":[],\"metodo\":\"tarjeta-ok\"}", cuerpo(0, "tarjeta-ok"),
                cuerpo(1, ""), "{}", "esto no es json")) {
            web.perform(compra("k", malo)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("PETICION_INVALIDA"))
                    .andExpect(jsonPath("$.mensaje").isNotEmpty());
        }
        web.perform(post("/api/pedidos").header("X-Internal-Token", "token").cookie(sesion("ana", "cliente")).contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo(1, "tarjeta-ok"))).andExpect(status().isBadRequest());
        web.perform(get("/api/pedidos/" + UUID.randomUUID()).header("X-Internal-Token", "token").cookie(sesion("ana", "cliente")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("NO_ENCONTRADO"));
        web.perform(get("/api/pedidos")).andExpect(status().isForbidden());
    }

    @Test
    void cadaClienteVeSoloSusPedidos() throws Exception {
        String clave = UUID.randomUUID().toString();
        String deAna = comprar(clave, 1, "tarjeta-ok");
        assertThat(ver(deAna).path("usuario").asText()).isEqualTo("ana");

        web.perform(get("/api/pedidos/" + deAna).header("X-Internal-Token", "token").cookie(sesion("luis", "cliente")))
                .andExpect(status().isNotFound());
        assertThat(listar("luis", "cliente")).doesNotContain(deAna);
        assertThat(listar("ana", "cliente")).contains(deAna);
        assertThat(listar("jefe", "admin")).contains(deAna);

        // Repetir la clave de Ana no le muestra su pedido a otro, este o no en Redis
        web.perform(post("/api/pedidos").header("X-Internal-Token", "token").cookie(sesion("luis", "cliente"))
                .header("Idempotency-Key", clave).contentType(MediaType.APPLICATION_JSON).content(cuerpo(1, "tarjeta-ok")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CLAVE_EN_USO"));
    }

    @Test
    void sinSesionNoSeCompraNiSeVenPedidos() throws Exception {
        web.perform(get("/api/pedidos").header("X-Internal-Token", "token")).andExpect(status().isUnauthorized());
        web.perform(post("/api/pedidos").header("X-Internal-Token", "token").header("Idempotency-Key", "sin-sesion")
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo(1, "tarjeta-ok")))
                .andExpect(status().isUnauthorized());
    }

    private String listar(String usuario, String rol) throws Exception {
        return web.perform(get("/api/pedidos").header("X-Internal-Token", "token").cookie(sesion(usuario, rol)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
}
