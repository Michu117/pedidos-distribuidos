package ec.unl.tienda.monitor;

import com.rabbitmq.client.Channel;

import ec.unl.tienda.comun.bus.MensajeJson;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;

@Component
public class ConsumidorMonitor {

    private static final Logger log =
        LoggerFactory.getLogger(ConsumidorMonitor.class);

    private final RegistroMensajes registro;
    private final EstadoNodos estados;
    private final MonitorWebSocket webSocket;

    public ConsumidorMonitor(
            RegistroMensajes registro,
            EstadoNodos estados,
            MonitorWebSocket webSocket) {

        this.registro = registro;
        this.estados = estados;
        this.webSocket = webSocket;
    }

    public void procesar(byte[] contenido) {
        Instant recibidoEn = Instant.now();

        var original = MensajeJson.leer(contenido);

        var observado = MensajeObservado.desde(
            original, recibidoEn
        );

        registro.registrar(observado);
        estados.observar(observado);
        webSocket.publicar(observado);
    }

    public void alLlegar(
            Message entrega, Channel canal)
            throws IOException {

        long etiqueta =
            entrega.getMessageProperties().getDeliveryTag();

        try {
            procesar(entrega.getBody());
        } catch (IllegalArgumentException e) {
            log.warn("Mensaje de monitor ilegible", e);
            canal.basicReject(etiqueta, false);
            return;
        } catch (RuntimeException e) {
            log.error("Error procesando mensaje del monitor", e);
            canal.basicReject(etiqueta, false);
            return;
        }

        canal.basicAck(etiqueta, false);
    }
}
