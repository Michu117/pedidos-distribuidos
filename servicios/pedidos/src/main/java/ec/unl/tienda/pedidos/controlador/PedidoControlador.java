package ec.unl.tienda.pedidos.controlador;

import ec.unl.tienda.pedidos.modelo.EstadoPedido;
import ec.unl.tienda.pedidos.modelo.Pedido;
import ec.unl.tienda.pedidos.procesador.ProcesadorCompra;
import ec.unl.tienda.pedidos.repositorio.PedidoRepositorio;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * API de pedidos (seccion 9 de la constitucion).
 * POST /api/pedidos con encabezado Idempotency-Key. Cuerpo: items y metodo. Responde 202 con pedidoId y estado.
 * GET /api/pedidos y GET /api/pedidos/{id}.
 */
@RestController
public class PedidoControlador {

    private static final String CLAVE_IDEMPOTENCIA = "idem:";

    private final PedidoRepositorio pedidos;
    private final StringRedisTemplate redis;
    private final ProcesadorCompra procesador;
    private final int nodoResponsable;

    public PedidoControlador(PedidoRepositorio pedidos, StringRedisTemplate redis,
                             ProcesadorCompra procesador, @Value("${NODO_ID}") int nodoResponsable) {
        this.pedidos = pedidos;
        this.redis = redis;
        this.procesador = procesador;
        this.nodoResponsable = nodoResponsable;
    }

    public record NuevaPeticion(List<NuevoItem> items, String metodo) {
        public record NuevoItem(long productoId, int cantidad) {}
    }

    public record Respuesta(String pedidoId, String estado) {}

    @PostMapping("/api/pedidos")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Respuesta crear(@RequestHeader(value = "Idempotency-Key", required = false) String clave,
                           @RequestBody NuevaPeticion peticion) {
        if (clave == null || clave.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta el encabezado Idempotency-Key");
        }
        if (peticion.items() == null || peticion.items().isEmpty()
                || peticion.items().stream().anyMatch(i -> i == null || i.cantidad() <= 0)
                || peticion.metodo() == null || peticion.metodo().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Se necesita al menos un producto con cantidad mayor que 0 y un metodo de pago");
        }

        // Idempotencia: primero Redis, despues la clave unica de la tabla como respaldo
        String claveRedis = CLAVE_IDEMPOTENCIA + clave;
        Boolean yaProcesada = redis.hasKey(claveRedis);
        if (Boolean.TRUE.equals(yaProcesada)) {
            String idExistente = redis.opsForValue().get(claveRedis);
            if (idExistente != null) {
                Pedido existente = pedidos.porId(UUID.fromString(idExistente))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pedido no encontrado"));
                return new Respuesta(existente.id().toString(), existente.estado().name());
            }
        }

        Pedido existentePorClave = pedidos.porClaveIdempotencia(clave).orElse(null);
        if (existentePorClave != null) {
            redis.opsForValue().set(claveRedis, existentePorClave.id().toString());
            return new Respuesta(existentePorClave.id().toString(), existentePorClave.estado().name());
        }

        BigDecimal total = peticion.items().stream()
            .map(i -> BigDecimal.valueOf(i.cantidad()).multiply(BigDecimal.valueOf(i.productoId())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<Pedido.ItemPedido> itemsLista = peticion.items().stream()
            .map(i -> new Pedido.ItemPedido(i.productoId(), i.cantidad(), BigDecimal.valueOf(i.productoId())))
            .toList();

        UUID id = pedidos.guardar(clave, nodoResponsable, total, peticion.metodo(), itemsLista);
        redis.opsForValue().set(claveRedis, id.toString());

        // Iniciar procesamiento en segundo plano; el HTTP ya respondio 202 (seccion 8.1)
        Pedido creado = pedidos.porId(id).orElseThrow();
        procesador.procesar(creado);

        return new Respuesta(id.toString(), EstadoPedido.RECIBIDO.name());
    }

    @GetMapping("/api/pedidos")
    public List<Pedido> listar() {
        return pedidos.todos();
    }

    @GetMapping("/api/pedidos/{id}")
    public Pedido obtener(@PathVariable UUID id) {
        return pedidos.porId(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pedido no encontrado"));
    }
}
