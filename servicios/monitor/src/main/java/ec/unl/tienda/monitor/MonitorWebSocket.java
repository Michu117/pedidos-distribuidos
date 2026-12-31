package ec.unl.tienda.monitor;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class MonitorWebSocket extends TextWebSocketHandler {

    private static final Logger log =
        LoggerFactory.getLogger(MonitorWebSocket.class);

    private final ObjectMapper json;

    private final Map<String, WebSocketSession> sesiones =
        new ConcurrentHashMap<>();

    public MonitorWebSocket(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public void afterConnectionEstablished(
            WebSocketSession sesion) {

        sesiones.put(
            sesion.getId(),
            new ConcurrentWebSocketSessionDecorator(
                sesion, 5000, 512 * 1024
            )
        );
    }

    @Override
    public void afterConnectionClosed(
            WebSocketSession sesion, CloseStatus estado) {

        sesiones.remove(sesion.getId());
    }

    @Override
    public void handleTransportError(
            WebSocketSession sesion, Throwable error) {

        sesiones.remove(sesion.getId());

        try {
            sesion.close(CloseStatus.SERVER_ERROR);
        } catch (Exception e) {
            log.debug("No se pudo cerrar la sesion", e);
        }
    }

    public void publicar(MensajeObservado mensaje) {
        final TextMessage texto;

        try {
            texto = new TextMessage(
                json.writeValueAsString(mensaje)
            );
        } catch (Exception e) {
            log.error("No se pudo serializar el mensaje", e);
            return;
        }

        sesiones.forEach((id, sesion) -> {
            try {
                if (sesion.isOpen()) {
                    sesion.sendMessage(texto);
                } else {
                    sesiones.remove(id, sesion);
                }
            } catch (Exception e) {
                sesiones.remove(id, sesion);

                try {
                    sesion.close(CloseStatus.SERVER_ERROR);
                } catch (Exception ignorado) {
                    // La sesion ya no esta disponible.
                }

                log.debug("Sesion WebSocket desconectada", e);
            }
        });
    }
}
