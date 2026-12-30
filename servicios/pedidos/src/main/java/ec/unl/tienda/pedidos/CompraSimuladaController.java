package ec.unl.tienda.pedidos;

import ec.unl.tienda.comun.simulado.PedidosSimulado;
import ec.unl.tienda.comun.web.ErrorApi;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provisional: recibe una compra y se la pasa a PedidosSimulado. No guarda el pedido, asi que
 * todavia no existen los GET ni se revisa Idempotency-Key.
 */
@RestController
public class CompraSimuladaController {

    public record Peticion(List<PedidosSimulado.Item> items, String metodo) {
    }

    public record Respuesta(String pedidoId, String estado) {
    }

    private final PedidosSimulado pedidos;

    public CompraSimuladaController(PedidosSimulado pedidos) {
        this.pedidos = pedidos;
    }

    @PostMapping("/api/pedidos")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Respuesta comprar(@RequestBody Peticion peticion) {
        if (peticion.items() == null || peticion.items().isEmpty()
                || peticion.items().stream().anyMatch(i -> i == null || i.cantidad() <= 0)
                || peticion.metodo() == null || peticion.metodo().isBlank()) {
            throw new ErrorApi(HttpStatus.BAD_REQUEST, "PETICION_INVALIDA",
                    "Se necesita al menos un producto con cantidad mayor que 0 y un metodo de pago");
        }
        return new Respuesta(pedidos.comprar(peticion.items(), peticion.metodo()).pedidoId(), "RECIBIDO");
    }
}
