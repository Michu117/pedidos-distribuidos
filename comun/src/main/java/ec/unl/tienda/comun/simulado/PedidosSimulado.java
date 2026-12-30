package ec.unl.tienda.comun.simulado;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.comun.provisional.PiezaSimulada;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Con cada compra envia los comandos en orden, espera las respuestas y publica un ejemplo de cada
 * traza. No guarda nada: no hay exclusion mutua, reintentos, idempotencia ni recuperacion. Las
 * trazas de los algoritmos que publica son inventadas. Lo reemplaza E3.
 */
public class PedidosSimulado implements PiezaSimulada {

    private static final Logger log = LoggerFactory.getLogger(PedidosSimulado.class);
    private static final Duration ESPERA = Duration.ofSeconds(5);
    private static final int VALIDADORES = 4;

    public record Item(long productoId, int cantidad) {
    }

    /** fin se completa con el estado final: CONFIRMADO o RECHAZADO. */
    public record Compra(String pedidoId, CompletableFuture<String> fin) {
    }

    private record ItemConPrecio(long productoId, int cantidad, BigDecimal precioUnitario) {
    }

    private static class Rechazo extends Exception {
        Rechazo(String motivo) {
            super(motivo);
        }
    }

    private final Bus bus;
    private final int nodo;
    /** Respuestas de cada pedido en curso, por su id. */
    private final Map<String, BlockingQueue<Mensaje>> respuestas = new ConcurrentHashMap<>();

    public PedidosSimulado(Bus bus, int nodo) {
        this.bus = bus;
        this.nodo = nodo;
        for (String tipo : List.of(Tipos.INVENTARIO_STOCK, Tipos.INVENTARIO_RESERVADO, Tipos.INVENTARIO_LIBERADO,
                Tipos.INVENTARIO_CONFIRMADO, Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO, Tipos.PAGO_REEMBOLSADO,
                Tipos.VALIDACION_DECIDIDA)) {
            bus.escuchar(tipo, this::entregar);
        }
    }

    /** Solo deja la respuesta para el hilo del pedido: aqui no se espera nada. */
    private void entregar(Mensaje m) {
        BlockingQueue<Mensaje> cola = m.correlacion() == null ? null : respuestas.get(m.correlacion());
        if (cola != null) {
            cola.add(m);
        }
    }

    /** Vuelve enseguida: la compra sigue en su propio hilo virtual. */
    public Compra comprar(List<Item> items, String metodo) {
        Compra compra = new Compra(UUID.randomUUID().toString(), new CompletableFuture<>());
        respuestas.put(compra.pedidoId(), new LinkedBlockingQueue<>());
        Thread.ofVirtual().name("pedido-" + compra.pedidoId()).start(() -> {
            try {
                compra.fin().complete(new EnCurso(compra.pedidoId(), items, metodo).procesar());
            } catch (Exception e) {
                log.error("La compra {} no termino: {}", compra.pedidoId(), e.toString());
                compra.fin().completeExceptionally(e);
            } finally {
                respuestas.remove(compra.pedidoId());
            }
        });
        return compra;
    }

    private class EnCurso {

        private final String pedido;
        private final List<Item> items;
        private final String metodo;
        private final long inicio = System.nanoTime();
        private final List<ItemConPrecio> reservados = new ArrayList<>();
        private String pagoId;

        EnCurso(String pedido, List<Item> items, String metodo) {
            this.pedido = pedido;
            this.items = items.stream().sorted(Comparator.comparingLong(Item::productoId)).toList();
            this.metodo = metodo;
        }

        String procesar() throws TimeoutException, InterruptedException {
            estado("RECIBIDO");
            String fin;
            try {
                avanzar();
                fin = "CONFIRMADO";
            } catch (Rechazo e) {
                log.info("Compra {} rechazada: {}", pedido, e.getMessage());
                devolver();
                fin = "RECHAZADO";
            }
            estado(fin);
            ejemplosDeTrazas();
            return fin;
        }

        private void avanzar() throws Rechazo, TimeoutException, InterruptedException {
            for (Item item : items) {
                reservar(item);
            }
            estado("STOCK_RESERVADO");

            BigDecimal total = reservados.stream()
                    .map(i -> i.precioUnitario().multiply(BigDecimal.valueOf(i.cantidad())))
                    .reduce(new BigDecimal("0.00"), BigDecimal::add);
            bus.enviarNegocio("pagos", Tipos.PAGO_AUTORIZAR, pedido, Map.of("monto", total, "metodo", metodo));
            Mensaje pago = esperar(Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO);
            if (pago.tipo().equals(Tipos.PAGO_RECHAZADO)) {
                throw new Rechazo("pago rechazado: " + pago.datos().path("motivo").asText());
            }
            pagoId = pago.datos().path("pagoId").asText();
            estado("PAGO_AUTORIZADO");

            Map<String, Object> solicitud = Map.of("items", reservados, "total", total,
                    "montoCobrado", pago.datos().path("montoCobrado"));
            for (int i = 1; i <= VALIDADORES; i++) {
                bus.enviarNodo("validacion-" + i, Tipos.VALIDACION_SOLICITAR, pedido, solicitud);
            }
            if (!decision().equals(Tipos.APROBAR)) {
                throw new Rechazo("los validadores rechazaron");
            }
            estado("VALIDADO");

            bus.enviarNegocio("inventario", Tipos.INVENTARIO_CONFIRMAR, pedido, null);
            esperar(Tipos.INVENTARIO_CONFIRMADO);
        }

        private void reservar(Item item) throws Rechazo, TimeoutException, InterruptedException {
            bus.enviarNegocio("inventario", Tipos.INVENTARIO_CONSULTAR, pedido, Map.of("productoId", item.productoId()));
            Mensaje stock = esperar(Tipos.INVENTARIO_STOCK);
            int disponible = stock.datos().path("disponible").asInt();
            if (disponible < item.cantidad()) {
                throw new Rechazo("no alcanza el stock del producto " + item.productoId());
            }
            bus.enviarNegocio("inventario", Tipos.INVENTARIO_RESERVAR, pedido, Map.of("productoId", item.productoId(),
                    "cantidad", item.cantidad(), "disponibleVisto", disponible));
            esperar(Tipos.INVENTARIO_RESERVADO);
            reservados.add(new ItemConPrecio(item.productoId(), item.cantidad(),
                    stock.datos().path("precio").decimalValue()));
        }

        /** Acepta la decision cuando llegan 2 iguales de validadores distintos. */
        private String decision() throws TimeoutException, InterruptedException {
            Map<String, Set<String>> quienes = new HashMap<>();
            while (true) {
                Mensaje m = esperar(Tipos.VALIDACION_DECIDIDA);
                String decision = m.datos().path("decision").asText();
                Set<String> iguales = quienes.computeIfAbsent(decision, d -> new HashSet<>());
                iguales.add(m.origen());
                if (iguales.size() == 2) {
                    return decision;
                }
            }
        }

        private void devolver() throws TimeoutException, InterruptedException {
            estado("COMPENSANDO");
            for (ItemConPrecio item : reservados) {
                bus.enviarNegocio("inventario", Tipos.INVENTARIO_LIBERAR, pedido, Map.of("productoId", item.productoId()));
                esperar(Tipos.INVENTARIO_LIBERADO);
            }
            if (pagoId != null) {
                bus.enviarNegocio("pagos", Tipos.PAGO_REEMBOLSAR, pedido, Map.of("pagoId", pagoId));
                esperar(Tipos.PAGO_REEMBOLSADO);
            }
        }

        private Mensaje esperar(String... tipos) throws TimeoutException, InterruptedException {
            long limite = System.nanoTime() + ESPERA.toNanos();
            while (true) {
                Mensaje m = respuestas.get(pedido).poll(limite - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (m == null) {
                    throw new TimeoutException("sin respuesta " + String.join(" o ", tipos));
                }
                if (List.of(tipos).contains(m.tipo())) {
                    return m;
                }
            }
        }

        private void estado(String estado) {
            long totalMs = Duration.ofNanos(System.nanoTime() - inicio).toMillis();
            bus.traza(Trazas.ESTADO_PEDIDO, pedido, new Trazas.EstadoPedido(estado, nodo, totalMs, false));
        }

        /** Valores inventados, para que las pantallas tengan que mostrar antes de unir las ramas. */
        private void ejemplosDeTrazas() {
            String recurso = "producto:" + items.getFirst().productoId();
            bus.traza(Trazas.PIDE_SC, null, new Trazas.PideSc(recurso, 1));
            bus.traza(Trazas.ENTRA_SC, null, new Trazas.EntraSc(recurso, 1, 5));
            bus.traza(Trazas.SALE_SC, null, new Trazas.SaleSc(recurso, 1));
            bus.traza(Trazas.NODO_CAIDO, null, new Trazas.Nodo(4));
            bus.traza(Trazas.NODO_VUELVE, null, new Trazas.Nodo(4));
            bus.traza(Trazas.COORDINADOR, null, new Trazas.Coordinador(4, 2000));
            bus.traza(Trazas.VOTO, pedido, new Trazas.Voto(1, Tipos.APROBAR, 1, false));
            bus.traza(Trazas.DECISION, pedido, new Trazas.Decision(Tipos.APROBAR,
                    Map.of("1", Tipos.APROBAR, "2", Tipos.APROBAR, "3", Tipos.APROBAR, "4", Tipos.APROBAR), 20));
            bus.traza(Trazas.MENSAJE_PERDIDO, null, new Trazas.MensajePerdido(Tipos.RA_REQUEST, "pedidos-2"));
        }
    }
}
