package ec.unl.tienda.inventario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.web.FirmaSesion;
import ec.unl.tienda.comun.web.Usuario;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/** Inventario con PostgreSQL y Redis reales y la tabla de infra/postgres. Se omite sin Docker. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"PROCESO=inventario", "INTERNAL_TOKEN=token",
        "SESION_CLAVE=clave-de-prueba-de-al-menos-32-caracteres",
        "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p"})
@AutoConfigureMockMvc
class ServicioInventarioTest {

    private static final long PRODUCTO = 1;

    @Container
    private static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:16-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath("../../infra/postgres/inventario.sql"),
                    "/docker-entrypoint-initdb.d/inventario.sql");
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
        BusEnMemoria bus(BusEnMemoria.Red red) {
            return red.nodo("inventario", new RelojProvisional());
        }
    }

    @Autowired
    private BusEnMemoria.Red red;
    @Autowired
    private MockMvc web;
    @Autowired
    private Catalogo catalogo;
    @Autowired
    private StringRedisTemplate redis;

    private final BlockingQueue<Mensaje> respuestas = new LinkedBlockingQueue<>();
    private BusEnMemoria pedidos;

    @BeforeEach
    void conectar() throws Exception {
        pedidos = red.nodo("pedidos-" + UUID.randomUUID(), new RelojProvisional());
        for (String tipo : new String[] {Tipos.INVENTARIO_STOCK, Tipos.INVENTARIO_RESERVADO,
                Tipos.INVENTARIO_LIBERADO, Tipos.INVENTARIO_CONFIRMADO}) {
            pedidos.escuchar(tipo, respuestas::add);
        }
        reiniciar(10);
    }

    @AfterEach
    void cerrar() {
        pedidos.close();
    }

    private void reiniciar(int stock) throws Exception {
        web.perform(post("/api/productos/1/reiniciar").header("X-Internal-Token", "token").cookie(sesion("admin"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"stock\":" + stock + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.disponible").value(stock))
                .andExpect(jsonPath("$.sobreventa").value(false));
    }

    private Mensaje pedir(String tipo, String pedido, Object datos) throws InterruptedException {
        pedidos.enviarNegocio("inventario", tipo, pedido, datos);
        Mensaje m = respuestas.poll(5, TimeUnit.SECONDS);
        assertThat(m).as("respuesta a " + tipo).isNotNull();
        assertThat(m.correlacion()).isEqualTo(pedido);
        return m;
    }

    private int consultar(String pedido) throws InterruptedException {
        return pedir(Tipos.INVENTARIO_CONSULTAR, pedido, Map.of("productoId", PRODUCTO)).datos().path("disponible").asInt();
    }

    private Mensaje reservar(String pedido, int cantidad, int visto) throws InterruptedException {
        return pedir(Tipos.INVENTARIO_RESERVAR, pedido,
                Map.of("productoId", PRODUCTO, "cantidad", cantidad, "disponibleVisto", visto));
    }

    private Producto producto() {
        return catalogo.listar().stream().filter(p -> p.id() == PRODUCTO).findFirst().orElseThrow();
    }

    @Test
    void consultaElStockYElPrecio() throws Exception {
        Mensaje m = pedir(Tipos.INVENTARIO_CONSULTAR, "p1", Map.of("productoId", PRODUCTO));
        assertThat(m.tipo()).isEqualTo(Tipos.INVENTARIO_STOCK);
        assertThat(m.datos().path("disponible").asInt()).isEqualTo(10);
        assertThat(m.datos().path("precio").decimalValue()).isEqualByComparingTo("45.00");
        assertThat(pedir(Tipos.INVENTARIO_CONSULTAR, "p1", Map.of("productoId", 999)).datos()
                .path("disponible").asInt()).isZero();
    }

    @Test
    void reservarRestaDeLoQueSeVio() throws Exception {
        assertThat(reservar("a", 2, 10).datos().path("cantidad").asInt()).isEqualTo(2);
        assertThat(producto().disponible()).isEqualTo(8);
        // Quien vio 10 antes de la reserva anterior pisa el valor: eso evita la exclusion mutua
        reservar("b", 1, 10);
        assertThat(producto().disponible()).isEqualTo(9);
    }

    @Test
    void reservarDosVecesNoCambiaElStockOtraVez() throws Exception {
        Mensaje primera = reservar("a", 2, 10);
        Mensaje segunda = reservar("a", 2, 8);
        assertThat(segunda.datos()).isEqualTo(primera.datos());
        assertThat(producto().disponible()).isEqualTo(8);
    }

    @Test
    void quienRetomaUnPedidoVeSuPropiaReserva() throws Exception {
        reiniciar(1);
        reservar("a", 1, 1);
        assertThat(consultar("otro")).isZero();
        assertThat(consultar("a")).isEqualTo(1);
    }

    @Test
    void liberarDevuelveElStockUnaSolaVez() throws Exception {
        reservar("a", 3, 10);
        for (int i = 0; i < 2; i++) {
            assertThat(pedir(Tipos.INVENTARIO_LIBERAR, "a", Map.of("productoId", PRODUCTO)).tipo())
                    .isEqualTo(Tipos.INVENTARIO_LIBERADO);
            assertThat(producto().disponible()).isEqualTo(10);
        }
        pedir(Tipos.INVENTARIO_LIBERAR, "sin-reserva", Map.of("productoId", PRODUCTO));
        assertThat(producto().disponible()).isEqualTo(10);
    }

    @Test
    void confirmarNoCambiaElStockYYaNoSeLibera() throws Exception {
        reservar("a", 3, 10);
        assertThat(pedir(Tipos.INVENTARIO_CONFIRMAR, "a", null).tipo()).isEqualTo(Tipos.INVENTARIO_CONFIRMADO);
        assertThat(pedir(Tipos.INVENTARIO_CONFIRMAR, "a", null).tipo()).isEqualTo(Tipos.INVENTARIO_CONFIRMADO);
        pedir(Tipos.INVENTARIO_LIBERAR, "a", Map.of("productoId", PRODUCTO));
        assertThat(producto().disponible()).isEqualTo(7);
    }

    @Test
    void laSobreventaSeDetectaYNoSeCorrige() throws Exception {
        reiniciar(1);
        reservar("a", 1, 1);
        assertThat(producto().sobreventa()).isFalse();
        reservar("b", 1, 1);
        assertThat(producto().sobreventa()).isTrue();
        reiniciar(1);
        assertThat(producto().sobreventa()).isFalse();
    }

    @Test
    void elCatalogoSeGuardaEnRedisYUnCambioLoBorra() throws Exception {
        web.perform(get("/api/productos").header("X-Internal-Token", "token")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8)).andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].precio").value(45.0)).andExpect(jsonPath("$[0].stockInicial").value(10));
        assertThat(redis.hasKey(Catalogo.CLAVE)).isTrue();
        assertThat(redis.getExpire(Catalogo.CLAVE)).isBetween(1L, 30L);
        reservar("a", 1, 10);
        assertThat(redis.hasKey(Catalogo.CLAVE)).isFalse();
        assertThat(producto().disponible()).isEqualTo(9);
    }

    @Test
    void reiniciarValidaLoQueRecibe() throws Exception {
        web.perform(post("/api/productos/999/reiniciar").header("X-Internal-Token", "token").cookie(sesion("admin"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"stock\":1}")).andExpect(status().isNotFound());
        web.perform(post("/api/productos/1/reiniciar").header("X-Internal-Token", "token").cookie(sesion("admin"))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
    }

    @Test
    void soloUnAdministradorReinicia() throws Exception {
        web.perform(post("/api/productos/1/reiniciar").header("X-Internal-Token", "token")
                .contentType(MediaType.APPLICATION_JSON).content("{\"stock\":5}")).andExpect(status().isUnauthorized());
        web.perform(post("/api/productos/1/reiniciar").header("X-Internal-Token", "token").cookie(sesion("cliente"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"stock\":5}")).andExpect(status().isForbidden());
    }

    private static Cookie sesion(String rol) {
        return new Cookie("sesion", new FirmaSesion("clave-de-prueba-de-al-menos-32-caracteres")
                .crear(new Usuario("alguien", rol), Instant.now()));
    }
}
