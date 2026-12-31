package ec.unl.tienda.comun.config;

import com.rabbitmq.client.Channel;
import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.bus.BusBase;
import ec.unl.tienda.comun.bus.BusRabbit;
import ec.unl.tienda.comun.bus.Exchange;
import ec.unl.tienda.comun.bus.FallosDeRed;
import ec.unl.tienda.comun.provisional.PiezaSimulada;
import ec.unl.tienda.comun.web.ControladorSalud;
import ec.unl.tienda.comun.web.FiltroSesion;
import ec.unl.tienda.comun.web.FiltroTokenInterno;
import ec.unl.tienda.comun.web.FirmaSesion;
import ec.unl.tienda.comun.web.ManejadorErrores;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareMessageListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Lo que recibe cada servicio con solo depender de comun: el Bus, sus colas, /health, el filtro del
 * token, el de la sesion y el formato de los errores.
 */
@AutoConfiguration(before = RabbitAutoConfiguration.class)
public class ComunAutoConfiguration {

    private static final long REINTENTO_MS = 2000;

    @Bean
    @ConditionalOnMissingBean
    public FallosDeRed fallosDeRed() {
        return new FallosDeRed();
    }

    @Bean
    public FiltroTokenInterno filtroTokenInterno(@Value("${INTERNAL_TOKEN}") String token) {
        return new FiltroTokenInterno(token);
    }

    @Bean
    public FirmaSesion firmaSesion(@Value("${SESION_CLAVE}") String clave) {
        return new FirmaSesion(clave);
    }

    @Bean
    public FiltroSesion filtroSesion(FirmaSesion firma, @Value("${tienda.rutas.libres:}") String[] libres,
                                     @Value("${tienda.rutas.con-sesion:}") String[] conSesion) {
        return new FiltroSesion(firma, libres, conSesion);
    }

    @Bean
    public ControladorSalud controladorSalud(BusBase bus, List<SimpleMessageListenerContainer> lectores) {
        return new ControladorSalud(bus, lectores);
    }

    @Bean
    public ManejadorErrores manejadorErrores() {
        return new ManejadorErrores();
    }

    /** Escribe en el registro que piezas simuladas usa este proceso. */
    @Bean
    public ApplicationListener<ApplicationReadyEvent> avisoDePiezasSimuladas(ObjectProvider<PiezaSimulada> piezas) {
        return evento -> LoggerFactory.getLogger("tienda").info("Piezas simuladas en uso: {}",
                piezas.stream().map(p -> p.getClass().getSimpleName()).sorted().toList());
    }

    /** No existe si una prueba trae su propio Bus, por ejemplo BusEnMemoria. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(Bus.class)
    static class ConRabbit {

        @Bean
        BusRabbit bus(@Value("${PROCESO}") String proceso, RelojLamport reloj, FallosDeRed fallos,
                      ConnectionFactory conexiones) {
            return new BusRabbit(proceso, reloj, fallos, conexiones);
        }

        /** Si la cola .nodo sigue ocupada por la conexion anterior, el lector lo intenta otra vez. */
        @Bean
        AmqpAdmin amqpAdmin(ConnectionFactory conexiones) {
            RabbitAdmin admin = new RabbitAdmin(conexiones);
            admin.setIgnoreDeclarationExceptions(true);
            return admin;
        }

        /**
         * Los exchanges los crea definitions.json. Se declaran tambien aqui, con los mismos valores,
         * por si un proceso se conecta antes de que termine rabbitmq-init: sin exchange no se podria
         * enlazar la cola .nodo.
         */
        @Bean
        Declarables exchanges() {
            return new Declarables(new TopicExchange(Exchange.NEGOCIO.nombre()),
                    new TopicExchange(Exchange.NODOS.nombre()),
                    new TopicExchange(Exchange.TRAZAS.nombre()),
                    new TopicExchange(Exchange.CONTROL.nombre()));
        }

        /** Exclusiva: se borra al desconectarse, para no leer mensajes viejos de los algoritmos. */
        @Bean
        @ConditionalOnProperty("tienda.cola-nodo")
        Queue colaNodo(@Value("${PROCESO}") String proceso) {
            return new Queue(Exchange.clave(proceso) + ".nodo", false, true, true);
        }

        @Bean
        @ConditionalOnProperty("tienda.cola-nodo")
        Declarables enlacesDeLaColaNodo(Queue colaNodo, @Value("${PROCESO}") String proceso) {
            String clave = Exchange.clave(proceso);
            TopicExchange nodos = new TopicExchange(Exchange.NODOS.nombre());
            TopicExchange control = new TopicExchange(Exchange.CONTROL.nombre());
            Declarables enlaces = new Declarables(
                    BindingBuilder.bind(colaNodo).to(nodos).with(clave),
                    BindingBuilder.bind(colaNodo).to(control).with(clave));
            if (proceso.startsWith("pedidos-")) {
                enlaces.getDeclarables().add(BindingBuilder.bind(colaNodo).to(nodos).with("pedidos.todos"));
            }
            return enlaces;
        }

        @Bean
        @ConditionalOnProperty("tienda.cola-nodo")
        SimpleMessageListenerContainer lectorNodo(ConnectionFactory conexiones, AmqpAdmin admin, BusRabbit bus,
                                                  Queue colaNodo) {
            return lector(conexiones, admin, colaNodo.getName(), 50, bus::alLlegarNodo);
        }

        /** prefetch 1: el siguiente comando se entrega cuando el anterior ya quedo guardado. */
        @Bean
        @ConditionalOnProperty("tienda.cola-negocio")
        SimpleMessageListenerContainer lectorNegocio(ConnectionFactory conexiones, AmqpAdmin admin, BusRabbit bus,
                                                     @Value("${PROCESO}") String proceso) {
            return lector(conexiones, admin, Exchange.clave(proceso) + ".negocio", 1, bus::alLlegarNegocio);
        }

        private interface AlLlegar {
            void atender(Message mensaje, Channel canal) throws Exception;
        }

        /** Un solo hilo por cola, con ack manual y reintento cada 2 s hasta que la cola exista. */
        private static SimpleMessageListenerContainer lector(ConnectionFactory conexiones, AmqpAdmin admin,
                                                             String cola, int prefetch, AlLlegar accion) {
            SimpleMessageListenerContainer lector = new SimpleMessageListenerContainer(conexiones);
            lector.setAmqpAdmin(admin);
            lector.setQueueNames(cola);
            lector.setConcurrentConsumers(1);
            lector.setPrefetchCount(prefetch);
            lector.setAcknowledgeMode(AcknowledgeMode.MANUAL);
            lector.setMissingQueuesFatal(false);
            lector.setDeclarationRetries(1);
            lector.setFailedDeclarationRetryInterval(REINTENTO_MS);
            lector.setRecoveryInterval(REINTENTO_MS);
            lector.setMessageListener((ChannelAwareMessageListener) accion::atender);
            return lector;
        }
    }
}
