package ec.unl.tienda.comun.bus;

import com.fasterxml.jackson.databind.JsonNode;
import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lo que comparten {@link BusRabbit} y {@link BusEnMemoria}: armar el mensaje, poner la marca,
 * aplicar los fallos de red y repartir lo que llega. Cada uno pone solo el transporte.
 */
public abstract class BusBase implements Bus {

    private final Logger log = LoggerFactory.getLogger(getClass());
    private final String proceso;
    private final RelojLamport reloj;
    private final FallosDeRed fallos;
    private final Map<String, List<Consumer<Mensaje>>> acciones = new ConcurrentHashMap<>();
    /** Marca y envio van juntos: los mensajes salen en el orden de sus marcas y por un solo canal. */
    private final ReentrantLock envio = new ReentrantLock();
    private final ScheduledExecutorService retrasados = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("retrasados").factory());

    protected BusBase(String proceso, RelojLamport reloj, FallosDeRed fallos) {
        this.proceso = proceso;
        this.reloj = reloj;
        this.fallos = fallos;
    }

    /** Entrega el mensaje al exchange. Se llama siempre con el candado de envio tomado. */
    protected abstract void transmitir(Exchange exchange, Mensaje mensaje);

    @Override
    public void enviarNegocio(String destino, String tipo, String correlacion, Object datos) {
        enviar(Exchange.NEGOCIO, destino, tipo, correlacion, datos);
    }

    @Override
    public void enviarNodo(String destino, String tipo, String correlacion, Object datos) {
        enviar(Tipos.esControl(tipo) ? Exchange.CONTROL : Exchange.NODOS, destino, tipo, correlacion, datos);
    }

    @Override
    public void traza(String evento, String correlacion, Object detalle) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("evento", evento);
        datos.put("detalle", MensajeJson.arbol(detalle));
        enviar(Exchange.TRAZAS, "monitor", Tipos.TRAZA, correlacion, datos);
    }

    @Override
    public void escuchar(String tipo, Consumer<Mensaje> accion) {
        acciones.computeIfAbsent(tipo, t -> new CopyOnWriteArrayList<>()).add(accion);
    }

    /** Verdadero si hay conexion con el transporte. */
    public boolean conectado() {
        return true;
    }

    public String proceso() {
        return proceso;
    }

    public FallosDeRed fallos() {
        return fallos;
    }

    private void enviar(Exchange exchange, String destino, String tipo, String correlacion, Object datos) {
        JsonNode contenido = MensajeJson.arbol(datos);
        envio.lock();
        try {
            Mensaje mensaje = new Mensaje(UUID.randomUUID(), tipo, 1, proceso, destino, marcaDeEnvio(tipo),
                    Instant.now().truncatedTo(ChronoUnit.MILLIS), correlacion, contenido);
            if (!fallos.afecta(tipo)) {
                transmitir(exchange, mensaje);
            } else if (fallos.sePierde()) {
                traza(Trazas.MENSAJE_PERDIDO, correlacion, new Trazas.MensajePerdido(tipo, destino));
            } else if (fallos.retrasoMs() > 0) {
                retrasados.schedule(() -> transmitirRetrasado(exchange, mensaje),
                        fallos.retrasoMs(), TimeUnit.MILLISECONDS);
            } else {
                transmitir(exchange, mensaje);
            }
        } finally {
            envio.unlock();
        }
    }

    private void transmitirRetrasado(Exchange exchange, Mensaje mensaje) {
        envio.lock();
        try {
            transmitir(exchange, mensaje);
        } catch (RuntimeException e) {
            log.warn("No salio el mensaje retrasado {} a {}: {}", mensaje.tipo(), mensaje.destino(), e.toString());
        } finally {
            envio.unlock();
        }
    }

    private long marcaDeEnvio(String tipo) {
        if (Tipos.esControl(tipo)) {
            return 0;
        }
        return Tipos.LATIDO.equals(tipo) ? reloj.actual() : reloj.evento();
    }

    /** Mueve el reloj y ejecuta las acciones registradas, en ese orden. */
    protected final void recibir(Mensaje mensaje) {
        if (Tipos.LATIDO.equals(mensaje.tipo())) {
            reloj.igualar(mensaje.lamport());
        } else if (!Tipos.esControl(mensaje.tipo())) {
            reloj.alRecibir(mensaje.lamport());
        }
        if (Tipos.CTRL_RED.equals(mensaje.tipo())) {
            fallos.configurar(mensaje.datos().path("perdida").asDouble(0), mensaje.datos().path("retrasoMs").asLong(0));
            log.info("Fallos de red: {}", mensaje.datos());
        }
        for (Consumer<Mensaje> accion : acciones.getOrDefault(mensaje.tipo(), List.of())) {
            accion.accept(mensaje);
        }
    }

    protected void cerrarRetrasados() {
        retrasados.shutdownNow();
    }
}
