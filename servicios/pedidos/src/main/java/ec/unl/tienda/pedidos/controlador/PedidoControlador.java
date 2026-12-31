package ec.unl.tienda.pedidos.controlador;

import ec.unl.tienda.comun.web.ErrorApi;
import ec.unl.tienda.pedidos.modelo.EstadoPedido;
import ec.unl.tienda.pedidos.modelo.Pedido;
import ec.unl.tienda.pedidos.procesador.ProcesadorCompra;
import ec.unl.tienda.pedidos.repositorio.PedidoRepositorio;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API de pedidos (constitucion, seccion 9). */
@RestController
@RequestMapping("/api/pedidos")
public class PedidoControlador {

    private static final Logger log = LoggerFactory.getLogger(PedidoControlador.class);
    private static final Duration DURACION_CLAVE = Duration.ofHours(24);
    private static final int CLAVE_MAXIMA = 200;
    private static final int CANTIDAD_MAXIMA = 10_000;

    public record Peticion(List<Linea> items, String metodo) {
        public record Linea(long productoId, int cantidad) {
        }
    }

    public record Respuesta(UUID pedidoId, EstadoPedido estado) {
    }

    private final PedidoRepositorio pedidos;
    private final StringRedisTemplate redis;
    private final ProcesadorCompra procesador;
    private final int yo;

    public PedidoControlador(PedidoRepositorio pedidos, StringRedisTemplate redis, ProcesadorCompra procesador,
                             @Value("${NODO_ID}") int yo) {
        this.pedidos = pedidos;
        this.redis = redis;
        this.procesador = procesador;
        this.yo = yo;
    }

    /**
     * Guarda el pedido y responde 202; la compra sigue en otro hilo. La misma Idempotency-Key devuelve
     * siempre el mismo pedido: Redis contesta rapido y la clave unica de la tabla lo garantiza.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Respuesta crear(@RequestHeader(value = "Idempotency-Key", required = false) String clave,
                           @RequestBody Peticion peticion) {
        exigir(clave != null && !clave.isBlank() && clave.length() <= CLAVE_MAXIMA,
                "Falta el encabezado Idempotency-Key, de hasta " + CLAVE_MAXIMA + " caracteres");
        Map<Long, Integer> items = productos(peticion);

        String claveRedis = "idem:" + clave;
        Optional<Pedido> repetido = Optional.ofNullable(intentar(() -> redis.opsForValue().get(claveRedis)))
                .flatMap(id -> pedidos.porId(UUID.fromString(id)));
        if (repetido.isPresent()) {
            return respuesta(repetido.get());
        }

        UUID id = UUID.randomUUID();
        boolean nuevo = pedidos.crear(id, clave, yo, peticion.metodo(), items);
        Respuesta respuesta = nuevo ? new Respuesta(id, EstadoPedido.RECIBIDO)
                : respuesta(pedidos.porClave(clave).orElseThrow());
        if (nuevo) {
            procesador.procesar(id);
        }
        intentar(() -> redis.opsForValue().setIfAbsent(claveRedis, respuesta.pedidoId().toString(), DURACION_CLAVE));
        return respuesta;
    }

    @GetMapping
    public List<Pedido> listar() {
        return pedidos.recientes();
    }

    @GetMapping("/{id}")
    public Pedido obtener(@PathVariable UUID id) {
        return pedidos.porId(id).orElseThrow(
                () -> new ErrorApi(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", "No existe el pedido " + id));
    }

    /** Cantidad por producto, en orden de id. Si un producto viene dos veces, se suman. */
    private static Map<Long, Integer> productos(Peticion peticion) {
        exigir(peticion.metodo() != null && !peticion.metodo().isBlank(), "Falta el metodo de pago");
        exigir(peticion.items() != null && !peticion.items().isEmpty(), "Falta al menos un producto");
        Map<Long, Integer> items = new TreeMap<>();
        for (Peticion.Linea linea : peticion.items()) {
            exigir(linea != null && linea.cantidad() > 0 && linea.cantidad() <= CANTIDAD_MAXIMA,
                    "Cada cantidad va de 1 a " + CANTIDAD_MAXIMA);
            items.merge(linea.productoId(), linea.cantidad(), Integer::sum);
        }
        return items;
    }

    private static Respuesta respuesta(Pedido p) {
        return new Respuesta(p.id(), p.estado());
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new ErrorApi(HttpStatus.BAD_REQUEST, "PETICION_INVALIDA", mensaje);
        }
    }

    /** Sin Redis se sigue: la tabla evita los duplicados. */
    private static <T> T intentar(Supplier<T> accion) {
        try {
            return accion.get();
        } catch (DataAccessException e) {
            log.warn("Redis no responde: {}", e.getMessage());
            return null;
        }
    }
}
