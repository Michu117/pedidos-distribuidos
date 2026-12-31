package ec.unl.tienda.inventario;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * El catalogo con copia en Redis (clave {@code catalogo}, 30 s). Cada cambio de stock borra la copia.
 * Un candado evita que una lectura vieja se guarde justo despues de borrarla; basta uno local, porque
 * hay un solo proceso de Inventario. Si Redis no responde, se lee de la base.
 */
@Component
public class Catalogo {

    static final String CLAVE = "catalogo";
    private static final Duration DURACION = Duration.ofSeconds(30);
    private static final Logger log = LoggerFactory.getLogger(Catalogo.class);

    private final InventarioRepositorio inventario;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final ReentrantLock candado = new ReentrantLock();

    public Catalogo(InventarioRepositorio inventario, StringRedisTemplate redis, ObjectMapper json) {
        this.inventario = inventario;
        this.redis = redis;
        this.json = json;
    }

    public List<Producto> listar() {
        candado.lock();
        try {
            String copia = intentar(() -> redis.opsForValue().get(CLAVE));
            if (copia != null) {
                return json.readValue(copia, new TypeReference<>() { });
            }
            List<Producto> productos = inventario.todos();
            String nueva = json.writeValueAsString(productos);
            intentar(() -> {
                redis.opsForValue().set(CLAVE, nueva, DURACION);
                return null;
            });
            return productos;
        } catch (JsonProcessingException e) {
            log.warn("La copia del catalogo no se entiende: {}", e.getMessage());
            return inventario.todos();
        } finally {
            candado.unlock();
        }
    }

    /** Hace un cambio en la base y borra la copia. */
    public <T> T cambiar(Supplier<T> cambio) {
        candado.lock();
        try {
            T resultado = cambio.get();
            intentar(() -> redis.delete(CLAVE));
            return resultado;
        } finally {
            candado.unlock();
        }
    }

    private <T> T intentar(Supplier<T> accion) {
        try {
            return accion.get();
        } catch (DataAccessException e) {
            log.warn("Redis no responde, se sigue sin copia: {}", e.getMessage());
            return null;
        }
    }
}
