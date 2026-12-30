package ec.unl.tienda.comun.bus;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.MessageProperties;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.RelojLamport;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;

/**
 * Bus sobre RabbitMQ. Publica todo por un mismo canal, para que RabbitMQ conserve el orden en que
 * salieron los mensajes: el monitor nunca ve entrar a un nodo antes de que salga el anterior.
 *
 * <p>Las colas y los hilos que las leen se arman en {@code ComunAutoConfiguration}.
 */
public class BusRabbit extends BusBase implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BusRabbit.class);
    private static final AMQP.BasicProperties TRANSITORIO =
            MessageProperties.BASIC.builder().contentType("application/json").build();
    private static final AMQP.BasicProperties PERSISTENTE =
            MessageProperties.PERSISTENT_BASIC.builder().contentType("application/json").build();

    private final ConnectionFactory conexiones;
    private Channel canal;

    public BusRabbit(String proceso, RelojLamport reloj, FallosDeRed fallos, ConnectionFactory conexiones) {
        super(proceso, reloj, fallos);
        this.conexiones = conexiones;
    }

    @Override
    protected void transmitir(Exchange exchange, Mensaje mensaje) {
        AMQP.BasicProperties propiedades = exchange == Exchange.NEGOCIO ? PERSISTENTE : TRANSITORIO;
        byte[] json = MensajeJson.escribir(mensaje);
        try {
            canal().basicPublish(exchange.nombre(), Exchange.clave(mensaje.destino()), propiedades, json);
        } catch (IOException | RuntimeException e) {
            canal = null; // el siguiente envio abre otro canal
            throw new AmqpException("No se pudo enviar " + mensaje.tipo() + " a " + mensaje.destino(), e);
        }
    }

    private Channel canal() {
        if (canal == null || !canal.isOpen()) {
            canal = conexiones.createConnection().createChannel(false);
        }
        return canal;
    }

    /** Verdadero si hay conexion con RabbitMQ. Si no la hay, intenta abrirla. */
    @Override
    public boolean conectado() {
        try {
            return conexiones.createConnection().isOpen();
        } catch (AmqpException e) {
            return false;
        }
    }

    /**
     * Cola .negocio: el ack se envia cuando la accion termino. Si falla, vuelve a la cola y, tras
     * tres reintentos, RabbitMQ la pasa a su .dlq. Un mensaje ilegible va directo a la .dlq.
     */
    public void alLlegarNegocio(Message entrega, Channel canalDeLectura) throws IOException {
        long etiqueta = entrega.getMessageProperties().getDeliveryTag();
        Mensaje mensaje;
        try {
            mensaje = MensajeJson.leer(entrega.getBody());
        } catch (IllegalArgumentException e) {
            log.error("Mensaje de negocio ilegible, pasa a la cola de fallidos: {}", e.getMessage());
            canalDeLectura.basicReject(etiqueta, false);
            return;
        }
        try {
            recibir(mensaje);
        } catch (RuntimeException e) {
            log.error("Fallo al atender {} de {}", mensaje.tipo(), mensaje.origen(), e);
            canalDeLectura.basicNack(etiqueta, false, true);
            return;
        }
        canalDeLectura.basicAck(etiqueta, false);
    }

    /** Cola .nodo: no se reintenta, porque un mensaje viejo de un algoritmo ya no sirve. */
    public void alLlegarNodo(Message entrega, Channel canalDeLectura) throws IOException {
        try {
            recibir(MensajeJson.leer(entrega.getBody()));
        } catch (RuntimeException e) {
            log.error("Fallo al atender un mensaje de los nodos", e);
        }
        canalDeLectura.basicAck(entrega.getMessageProperties().getDeliveryTag(), false);
    }

    @Override
    public void close() {
        cerrarRetrasados();
    }
}
