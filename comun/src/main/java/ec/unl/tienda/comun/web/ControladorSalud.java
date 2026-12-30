package ec.unl.tienda.comun.web;

import ec.unl.tienda.comun.bus.BusBase;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** GET /health: 200 si hay conexion con RabbitMQ y se estan leyendo las colas del proceso; si no, 503. */
@RestController
public class ControladorSalud {

    private final BusBase bus;
    private final List<SimpleMessageListenerContainer> lectores;

    public ControladorSalud(BusBase bus, List<SimpleMessageListenerContainer> lectores) {
        this.bus = bus;
        this.lectores = lectores;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> salud() {
        boolean listo = bus.conectado() && lectores.stream().allMatch(l -> l.getActiveConsumerCount() > 0);
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("proceso", bus.proceso());
        cuerpo.put("estado", listo ? "ok" : "sin conexion");
        return ResponseEntity.status(listo ? 200 : 503).body(cuerpo);
    }
}
