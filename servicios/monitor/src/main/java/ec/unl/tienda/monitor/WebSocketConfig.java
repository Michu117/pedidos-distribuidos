package ec.unl.tienda.monitor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final MonitorWebSocket monitor;
    private final String[] origenesPermitidos;

    public WebSocketConfig(
            MonitorWebSocket monitor,
            @Value("${tienda.monitor.origenes-permitidos:}")
            String[] origenesPermitidos) {

        this.monitor = monitor;
        this.origenesPermitidos = origenesPermitidos;
    }

    @Override
    public void registerWebSocketHandlers(
            WebSocketHandlerRegistry registry) {

        registry.addHandler(monitor, "/ws/monitor")
                .setAllowedOrigins(origenesPermitidos);
    }
}
