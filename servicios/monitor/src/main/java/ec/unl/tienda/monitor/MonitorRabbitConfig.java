package ec.unl.tienda.monitor;

import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareMessageListener;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = "tienda.monitor.rabbit-activo",
    havingValue = "true",
    matchIfMissing = true
)
public class MonitorRabbitConfig {

    @Bean
    public SimpleMessageListenerContainer lectorMonitor(
            ConnectionFactory conexiones,
            AmqpAdmin admin,
            ConsumidorMonitor consumidor) {

        var lector =
            new SimpleMessageListenerContainer(conexiones);

        lector.setAmqpAdmin(admin);
        lector.setQueueNames("monitor.copia");
        lector.setConcurrentConsumers(1);
        lector.setPrefetchCount(50);
        lector.setAcknowledgeMode(AcknowledgeMode.MANUAL);

        lector.setMissingQueuesFatal(false);
        lector.setDeclarationRetries(1);
        lector.setFailedDeclarationRetryInterval(2000);
        lector.setRecoveryInterval(2000);

        lector.setMessageListener(
            (ChannelAwareMessageListener) consumidor::alLlegar
        );

        return lector;
    }
}
