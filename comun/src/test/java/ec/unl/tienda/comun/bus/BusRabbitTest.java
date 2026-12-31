package ec.unl.tienda.comun.bus;

import static org.assertj.core.api.Assertions.assertThat;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.Tipos;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** El Bus contra un RabbitMQ de verdad. Se omite si la PC no tiene Docker en marcha. */
@Testcontainers(disabledWithoutDocker = true)
class BusRabbitTest {

    @Container
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");

    @Configuration
    @EnableAutoConfiguration
    static class Proceso {
    }

    private final List<ConfigurableApplicationContext> procesos = new ArrayList<>();
    private Connection conexion;
    private Channel canal;

    @BeforeEach
    void crearColas() throws Exception {
        ConnectionFactory fabrica = new ConnectionFactory();
        fabrica.setUri(RABBIT.getAmqpUrl());
        conexion = fabrica.newConnection();
        canal = conexion.createChannel();
        canal.exchangeDeclare("tienda.negocio", "topic", true);
        canal.exchangeDeclare("tienda.dlx", "direct", true);
        canal.queueDeclare("pagos.negocio.dlq", true, false, false, Map.of("x-queue-type", "quorum"));
        canal.queueBind("pagos.negocio.dlq", "tienda.dlx", "pagos.negocio.dlq");
        canal.queueDeclare("pagos.negocio", true, false, false, Map.of("x-queue-type", "quorum",
                "x-delivery-limit", 3, "x-dead-letter-exchange", "tienda.dlx",
                "x-dead-letter-routing-key", "pagos.negocio.dlq"));
        canal.queueBind("pagos.negocio", "tienda.negocio", "pagos");
        canal.queuePurge("pagos.negocio");
        canal.queuePurge("pagos.negocio.dlq");
    }

    @AfterEach
    void cerrar() throws Exception {
        procesos.forEach(ConfigurableApplicationContext::close);
        conexion.close();
    }

    private ConfigurableApplicationContext arrancar(String proceso, boolean negocio) {
        ConfigurableApplicationContext contexto = new SpringApplicationBuilder(Proceso.class)
                .web(WebApplicationType.SERVLET)
                .properties("spring.config.import=classpath:comun.yml", "server.port=0",
                        "PROCESO=" + proceso, "INTERNAL_TOKEN=token",
        "SESION_CLAVE=clave-de-prueba-de-al-menos-32-caracteres",
                        "RABBIT_HOST=" + RABBIT.getHost(), "spring.rabbitmq.port=" + RABBIT.getAmqpPort(),
                        "RABBIT_USER=guest", "RABBIT_PASS=guest",
                        "tienda.cola-nodo=true", "tienda.cola-negocio=" + negocio)
                .run();
        procesos.add(contexto);
        return contexto;
    }

    private static int salud(ConfigurableApplicationContext proceso) {
        String puerto = proceso.getEnvironment().getProperty("local.server.port");
        return new TestRestTemplate().getForEntity("http://localhost:" + puerto + "/health", String.class)
                .getStatusCode().value();
    }

    private static void esperar(ConfigurableApplicationContext proceso) throws InterruptedException {
        long limite = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (salud(proceso) != 200) {
            assertThat(System.nanoTime()).as("el proceso no llego a estar listo").isLessThan(limite);
            Thread.sleep(100);
        }
    }

    @Test
    void entregaMensajesDeNodosYDeNegocioEntreProcesos() throws Exception {
        var uno = arrancar("pedidos-1", false);
        var pagos = arrancar("pagos", true);
        esperar(uno);
        esperar(pagos);
        BlockingQueue<Mensaje> recibidos = new LinkedBlockingQueue<>();
        pagos.getBean(Bus.class).escuchar(Tipos.PAGO_AUTORIZAR, recibidos::add);
        uno.getBean(Bus.class).escuchar(Tipos.LATIDO, recibidos::add);
        uno.getBean(Bus.class).escuchar(Tipos.CTRL_RED, recibidos::add);

        uno.getBean(Bus.class).enviarNegocio("pagos", Tipos.PAGO_AUTORIZAR, "p1", Map.of("metodo", "tarjeta-ok"));
        Mensaje pago = recibidos.poll(5, TimeUnit.SECONDS);
        assertThat(pago.origen()).isEqualTo("pedidos-1");
        assertThat(pago.correlacion()).isEqualTo("p1");
        assertThat(pago.lamport()).isEqualTo(1);
        assertThat(pagos.getBean(RelojLamport.class).actual()).isEqualTo(1);

        pagos.getBean(Bus.class).enviarNodo("pedidos-todos", Tipos.LATIDO, null, null);
        assertThat(recibidos.poll(5, TimeUnit.SECONDS).tipo()).isEqualTo("LATIDO");
        pagos.getBean(Bus.class).enviarNodo("pedidos-1", Tipos.CTRL_RED, null, Map.of("perdida", 0.5));
        assertThat(recibidos.poll(5, TimeUnit.SECONDS).lamport()).isZero();
    }

    @Test
    void trasTresFallosElMensajePasaALaColaDeFallidos() throws Exception {
        var pagos = arrancar("pagos", true);
        esperar(pagos);
        pagos.getBean(Bus.class).escuchar(Tipos.PAGO_AUTORIZAR, m -> {
            throw new IllegalStateException("fallo de prueba");
        });
        pagos.getBean(Bus.class).enviarNegocio("pagos", Tipos.PAGO_AUTORIZAR, "fallido", null);

        GetResponse fallido = null;
        for (int i = 0; i < 100 && fallido == null; i++) {
            Thread.sleep(100);
            fallido = canal.basicGet("pagos.negocio.dlq", true);
        }
        assertThat(fallido).isNotNull();
        assertThat(MensajeJson.leer(fallido.getBody()).correlacion()).isEqualTo("fallido");
    }

    @Test
    void siLaColaNodoSigueOcupadaReintentaHastaTenerla() throws Exception {
        // La conexion anterior de este proceso todavia no se libera
        ConnectionFactory fabrica = new ConnectionFactory();
        fabrica.setUri(RABBIT.getAmqpUrl());
        Connection anterior = fabrica.newConnection();
        anterior.createChannel().queueDeclare("pedidos.2.nodo", false, true, true, null);

        var dos = arrancar("pedidos-2", false);
        assertThat(salud(dos)).isEqualTo(503);
        anterior.close();
        esperar(dos);

        BlockingQueue<Mensaje> recibidos = new LinkedBlockingQueue<>();
        dos.getBean(Bus.class).escuchar(Tipos.RA_REPLY, recibidos::add);
        dos.getBean(Bus.class).enviarNodo("pedidos-2", Tipos.RA_REPLY, null, null);
        assertThat(recibidos.poll(5, TimeUnit.SECONDS)).as("la cola quedo enlazada").isNotNull();
    }
}
