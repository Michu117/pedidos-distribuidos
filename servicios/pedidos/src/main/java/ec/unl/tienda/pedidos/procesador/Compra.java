package ec.unl.tienda.pedidos.procesador;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.ExclusionMutua;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.pedidos.modelo.EstadoPedido;
import ec.unl.tienda.pedidos.modelo.Pedido;
import ec.unl.tienda.pedidos.modelo.Pedido.Item;
import ec.unl.tienda.pedidos.repositorio.PedidoRepositorio;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.dao.DataAccessException;

/**
 * Lleva un pedido desde su estado guardado hasta CONFIRMADO o RECHAZADO (constitucion, seccion 8).
 * Corre en su propio hilo virtual.
 *
 * <p>Cada paso lee el pedido de la base, hace lo que toca segun su estado y guarda el siguiente. Por
 * eso retomarlo despues de una caida es lo mismo que seguir: todos los comandos se pueden repetir.
 */
class Compra implements Runnable {

    /** Esperas de los comandos y del permiso de Ricart-Agrawala. */
    record Tiempos(Duration respuesta, int intentos, Duration permiso, Duration pausa) {
        static final Tiempos NORMALES =
                new Tiempos(Duration.ofSeconds(5), 3, Duration.ofSeconds(90), Duration.ofSeconds(1));
    }

    /** Un motivo para rechazar el pedido: se devuelve lo que se haya tomado. */
    private static final class Rechazo extends Exception {
        Rechazo(String motivo) {
            super(motivo);
        }
    }

    /** Otro nodo retomo el pedido. */
    private static final class YaNoEsMio extends RuntimeException {
    }

    private static final Logger log = LoggerFactory.getLogger(Compra.class);
    private static final int DECISIONES_IGUALES = 2;

    private final UUID id;
    private final int yo;
    private final boolean retomada;
    private final BlockingQueue<Mensaje> buzon;
    private final Bus bus;
    private final ExclusionMutua exclusion;
    private final PedidoRepositorio pedidos;
    private final Tiempos tiempos;
    private final long inicio = System.nanoTime();

    // Lo que solo se sabe si este mismo hilo hizo el paso anterior
    private BigDecimal cobrado;
    private boolean pagoRechazado;
    private final Set<Long> quizasReservados = new HashSet<>();

    Compra(UUID id, int yo, boolean retomada, BlockingQueue<Mensaje> buzon, Bus bus, ExclusionMutua exclusion,
           PedidoRepositorio pedidos, Tiempos tiempos) {
        this.id = id;
        this.yo = yo;
        this.retomada = retomada;
        this.buzon = buzon;
        this.bus = bus;
        this.exclusion = exclusion;
        this.pedidos = pedidos;
        this.tiempos = tiempos;
    }

    @Override
    public void run() {
        boolean anunciado = false;
        while (true) {
            try {
                Pedido p = pedidos.porId(id).orElseThrow(YaNoEsMio::new);
                if (p.nodoResponsable() != yo) {
                    throw new YaNoEsMio();
                }
                if (!anunciado) {
                    trazar(p, p.estado());
                    anunciado = true;
                }
                if (p.estado().esFinal()) {
                    return;
                }
                paso(p);
            } catch (YaNoEsMio e) {
                log.info("Pedido {}: lo sigue otro nodo", id);
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (DataAccessException | AmqpException e) {
                // La base o RabbitMQ no responden: el estado esta guardado, se intenta de nuevo
                log.warn("Pedido {}: se reintenta el paso: {}", id, e.toString());
                if (!pausar()) {
                    return;
                }
            }
        }
    }

    private void paso(Pedido p) throws InterruptedException {
        try {
            switch (p.estado()) {
                case RECIBIDO -> reservar(p);
                case STOCK_RESERVADO -> cobrar(p);
                case PAGO_AUTORIZADO -> validar(p);
                case VALIDADO -> confirmar(p);
                case COMPENSANDO -> compensar(p);
                default -> { }
            }
        } catch (Rechazo e) {
            pasar(p, EstadoPedido.COMPENSANDO, null, e.getMessage());
        }
    }

    // ---------------------------------------------------------------- Los pasos

    /** Un producto a la vez y en orden de id. Leer y escribir el stock va dentro de la seccion critica. */
    private void reservar(Pedido p) throws Rechazo, InterruptedException {
        Map<Long, BigDecimal> precios = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Item item : p.items()) {
            long producto = item.productoId();
            String recurso = recurso(producto);
            try {
                exclusion.entrar(recurso, tiempos.permiso());
            } catch (TimeoutException e) {
                throw new Rechazo("No se obtuvo el permiso para el producto " + producto);
            }
            try {
                Mensaje stock = pedir("inventario", Tipos.INVENTARIO_CONSULTAR, Map.of("productoId", producto),
                        producto, Tipos.INVENTARIO_STOCK);
                int disponible = stock.datos().path("disponible").asInt();
                if (disponible < item.cantidad()) {
                    throw new Rechazo("Sin stock suficiente del producto " + producto);
                }
                quizasReservados.add(producto);
                pedir("inventario", Tipos.INVENTARIO_RESERVAR, Map.of("productoId", producto,
                        "cantidad", item.cantidad(), "disponibleVisto", disponible), producto, Tipos.INVENTARIO_RESERVADO);
                BigDecimal precio = stock.datos().path("precio").decimalValue();
                precios.put(producto, precio);
                total = total.add(precio.multiply(BigDecimal.valueOf(item.cantidad())));
            } catch (TimeoutException e) {
                throw new Rechazo("Inventario no responde");
            } finally {
                exclusion.salir(recurso);
            }
        }
        if (!pedidos.stockReservado(id, yo, precios, total)) {
            throw new YaNoEsMio();
        }
        trazar(p, EstadoPedido.STOCK_RESERVADO);
    }

    private void cobrar(Pedido p) throws Rechazo, InterruptedException {
        Mensaje pago;
        try {
            pago = autorizar(p);
        } catch (TimeoutException e) {
            throw new Rechazo("Pagos no responde"); // al compensar se averigua si llego a cobrar
        }
        if (pago.tipo().equals(Tipos.PAGO_RECHAZADO)) {
            pagoRechazado = true;
            throw new Rechazo(pago.datos().path("motivo").asText("Pago rechazado"));
        }
        cobrado = pago.datos().path("montoCobrado").decimalValue();
        pasar(p, EstadoPedido.PAGO_AUTORIZADO, pagoId(pago), null);
    }

    /** Vale la decision que envien dos validadores distintos: con un solo traidor, uno es leal. */
    private void validar(Pedido p) throws Rechazo, InterruptedException {
        if (cobrado == null) { // retomado: Pagos repite cuanto cobro, sin cobrar otra vez
            try {
                cobrado = autorizar(p).datos().path("montoCobrado").decimalValue();
            } catch (TimeoutException e) {
                throw new Rechazo("Pagos no responde");
            }
        }
        Map<String, Object> solicitud = Map.of("items", p.items(), "total", p.total(), "montoCobrado", cobrado);
        Map<String, String> decisiones = new HashMap<>();
        for (int intento = 0; intento < tiempos.intentos(); intento++) {
            for (int v = 1; v <= 4; v++) {
                bus.enviarNodo("validacion-" + v, Tipos.VALIDACION_SOLICITAR, id.toString(), solicitud);
            }
            long fin = System.nanoTime() + tiempos.respuesta().toNanos();
            Mensaje m;
            while ((m = recoger(fin, null, Tipos.VALIDACION_DECIDIDA)) != null) {
                String decision = m.datos().path("decision").asText();
                decisiones.put(m.origen(), decision);
                if (decisiones.values().stream().filter(decision::equals).count() >= DECISIONES_IGUALES) {
                    if (!decision.equals(Tipos.APROBAR)) {
                        throw new Rechazo("Los validadores rechazaron el pedido");
                    }
                    pasar(p, EstadoPedido.VALIDADO, null, null);
                    return;
                }
            }
        }
        throw new Rechazo("Los validadores no llegaron a una decision");
    }

    /** Ya esta cobrado y aprobado: se insiste hasta que Inventario conteste. */
    private void confirmar(Pedido p) throws InterruptedException {
        insistir("inventario", Tipos.INVENTARIO_CONFIRMAR, null, null, Tipos.INVENTARIO_CONFIRMADO);
        pasar(p, EstadoPedido.CONFIRMADO, null, null);
    }

    /** Devuelve el stock y el dinero. No se rinde: rechazar sin devolver dejaria el sistema mal. */
    private void compensar(Pedido p) throws InterruptedException {
        boolean pasoPorReserva = p.total().signum() > 0;
        for (Item item : p.items()) {
            // Si el pedido es retomado no se sabe que alcanzo a reservar: liberar de mas no cambia nada
            if (retomada || pasoPorReserva || quizasReservados.contains(item.productoId())) {
                liberar(item.productoId());
            }
        }
        UUID pago = p.pagoId();
        if (pago == null && pasoPorReserva && !pagoRechazado) {
            // El cobro se pidio y no se supo el resultado
            Mensaje respuesta = insistir("pagos", Tipos.PAGO_AUTORIZAR, cobro(p), null,
                    Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO);
            pago = respuesta.tipo().equals(Tipos.PAGO_AUTORIZADO) ? pagoId(respuesta) : null;
        }
        if (pago != null) {
            insistir("pagos", Tipos.PAGO_REEMBOLSAR, Map.of("pagoId", pago), null, Tipos.PAGO_REEMBOLSADO);
        }
        pasar(p, EstadoPedido.RECHAZADO, pago, null);
    }

    private void liberar(long producto) throws InterruptedException {
        String recurso = recurso(producto);
        while (true) {
            try {
                exclusion.entrar(recurso, tiempos.permiso());
                break;
            } catch (TimeoutException e) {
                log.warn("Pedido {}: sigue esperando permiso para devolver el producto {}", id, producto);
            }
        }
        try {
            insistir("inventario", Tipos.INVENTARIO_LIBERAR, Map.of("productoId", producto), producto,
                    Tipos.INVENTARIO_LIBERADO);
        } finally {
            exclusion.salir(recurso);
        }
    }

    // ---------------------------------------------------------------- Comandos

    private Mensaje autorizar(Pedido p) throws TimeoutException, InterruptedException {
        return pedir("pagos", Tipos.PAGO_AUTORIZAR, cobro(p), null, Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO);
    }

    private static Map<String, Object> cobro(Pedido p) {
        return Map.of("monto", p.total(), "metodo", p.metodoPago());
    }

    /** Envia el comando y espera 5 s su respuesta, hasta 3 veces. */
    private Mensaje pedir(String destino, String tipo, Object datos, Long producto, String... respuestas)
            throws TimeoutException, InterruptedException {
        buzon.removeIf(m -> List.of(respuestas).contains(m.tipo())); // restos de un intento anterior
        for (int intento = 0; intento < tiempos.intentos(); intento++) {
            long fin = System.nanoTime() + tiempos.respuesta().toNanos();
            try {
                bus.enviarNegocio(destino, tipo, id.toString(), datos);
            } catch (AmqpException e) {
                log.warn("Pedido {}: no salio {}: {}", id, tipo, e.toString());
            }
            Mensaje m = recoger(fin, producto, respuestas);
            if (m != null) {
                return m;
            }
        }
        throw new TimeoutException(destino + " no responde a " + tipo);
    }

    /** Repite el comando hasta que haya respuesta o deje de ser el responsable. */
    private Mensaje insistir(String destino, String tipo, Object datos, Long producto, String... respuestas)
            throws InterruptedException {
        while (true) {
            try {
                return pedir(destino, tipo, datos, producto, respuestas);
            } catch (TimeoutException e) {
                log.warn("Pedido {}: {}, se insiste", id, e.getMessage());
                if (pedidos.porId(id).filter(p -> p.nodoResponsable() == yo).isEmpty()) {
                    throw new YaNoEsMio();
                }
            }
        }
    }

    /** La siguiente respuesta de esos tipos, o null si se acaba el tiempo. Descarta las demas. */
    private Mensaje recoger(long fin, Long producto, String... tipos) throws InterruptedException {
        while (true) {
            Mensaje m = buzon.poll(fin - System.nanoTime(), TimeUnit.NANOSECONDS);
            if (m == null) {
                return null;
            }
            boolean esElProducto = producto == null || m.datos().path("productoId").asLong() == producto;
            if (esElProducto && List.of(tipos).contains(m.tipo())) {
                return m;
            }
        }
    }

    // ---------------------------------------------------------------- Estado

    private void pasar(Pedido p, EstadoPedido hasta, UUID pagoId, String motivo) {
        if (!pedidos.cambiar(id, yo, p.estado(), hasta, pagoId, motivo)) {
            throw new YaNoEsMio();
        }
        trazar(p, hasta);
    }

    /** La traza es para el panel y las mediciones: si no sale, el pedido sigue. */
    private void trazar(Pedido p, EstadoPedido estado) {
        // Un pedido retomado se creo con el reloj de otra PC, asi que su tiempo es aproximado
        Duration total = retomada ? Duration.between(p.creadoEn(), Instant.now())
                : Duration.ofNanos(System.nanoTime() - inicio);
        try {
            bus.traza(Trazas.ESTADO_PEDIDO, id.toString(),
                    new Trazas.EstadoPedido(estado.name(), yo, Math.max(0, total.toMillis()), retomada));
        } catch (AmqpException e) {
            log.warn("Pedido {}: no salio la traza {}", id, estado);
        }
    }

    private boolean pausar() {
        try {
            Thread.sleep(tiempos.pausa());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static String recurso(long producto) {
        return "producto:" + producto;
    }

    private static UUID pagoId(Mensaje pago) {
        return UUID.fromString(pago.datos().path("pagoId").asText());
    }
}
