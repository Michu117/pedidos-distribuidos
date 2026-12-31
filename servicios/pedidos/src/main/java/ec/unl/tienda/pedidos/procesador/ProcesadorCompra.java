package ec.unl.tienda.pedidos.procesador;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.ExclusionMutua;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.pedidos.modelo.EstadoPedido;
import ec.unl.tienda.pedidos.modelo.Pedido;
import ec.unl.tienda.pedidos.repositorio.PedidoRepositorio;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * E3: procesa un pedido por los estados de la constitucion (seccion 8.1).
 *
 * <p>RECIBIDO -> STOCK_RESERVADO -> PAGO_AUTORIZADO -> VALIDADO -> CONFIRMADO.
 * Cualquier fallo lleva a COMPENSANDO -> RECHAZADO. El estado se guarda antes de enviar el siguiente
 * comando. Cada pedido corre en su propio hilo virtual.
 *
 * <p>Isaac: esta es la primera versión base del procesador. Revisala, ajustala y hazla tuya.
 * Los nombres de mensajes, campos y rutas son exactamente los de la constitucion seccion 5 y 8.
 */
@Service
public class ProcesadorCompra {

    private static final int MAX_REINTENTOS = 3;
    private static final Duration TIEMPO_ESPERA = Duration.ofSeconds(5);

    private final Bus bus;
    private final ExclusionMutua exclusion;
    private final PedidoRepositorio repositorio;
    private final int yo;
    private final Map<String, CompletableFuture<Mensaje>> respuestasPendientes = new ConcurrentHashMap<>();

    public ProcesadorCompra(Bus bus, ExclusionMutua exclusion, PedidoRepositorio repositorio,
                            @Value("${NODO_ID}") int yo) {
        this.bus = bus;
        this.exclusion = exclusion;
        this.repositorio = repositorio;
        this.yo = yo;

        // Registrar listeners para todas las respuestas de negocio. Las acciones terminan rapido:
        // solo completan el futuro que el hilo virtual del pedido esta esperando.
        List<String> tiposRespuesta = List.of(
            Tipos.INVENTARIO_STOCK, Tipos.INVENTARIO_RESERVADO, Tipos.INVENTARIO_LIBERADO,
            Tipos.INVENTARIO_CONFIRMADO, Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO,
            Tipos.PAGO_REEMBOLSADO, Tipos.VALIDACION_DECIDIDA
        );
        for (String tipo : tiposRespuesta) {
            bus.escuchar(tipo, m -> {
                String correlacion = m.correlacion();
                if (correlacion == null) {
                    return;
                }
                CompletableFuture<Mensaje> futuro = respuestasPendientes.remove(correlacion);
                if (futuro != null) {
                    futuro.complete(m);
                }
            });
        }
    }

    /** Inicia el procesamiento de un pedido en su propio hilo virtual. */
    public void procesar(Pedido pedido) {
        Thread.ofVirtual().name("pedido-" + pedido.id()).start(() -> {
            try {
                avanzar(pedido);
            } catch (Exception e) {
                try {
                    compensar(pedido);
                } catch (Exception ex) {
                    // Errores de compensacion no detienen el rechazo del pedido
                }
                repositorio.actualizarEstado(pedido.id(), EstadoPedido.RECHAZADO,
                    pedido.metodoPago(), null, e.getMessage(), null);
                traza(pedido, EstadoPedido.RECHAZADO, false);
            }
        });
    }

    /** Avance del pedido por todos los estados hasta CONFIRMADO o RECHAZADO. */
    private void avanzar(Pedido pedido) throws Exception {
        // RECIBIDO ya fue guardado por el controlador; solo publicamos la traza
        traza(pedido, EstadoPedido.RECIBIDO, false);

        // Reservar stock por producto, en orden de id (seccion 8.2)
        List<Pedido.ItemPedido> items = pedido.items().stream()
            .sorted((a, b) -> Long.compare(a.productoId(), b.productoId()))
            .toList();

        for (Pedido.ItemPedido item : items) {
            String recurso = "producto:" + item.productoId();
            exclusion.entrar(recurso, Duration.ofSeconds(10));
            try {
                consultarStock(pedido.id(), item);
                reservarStock(pedido.id(), item);
            } finally {
                exclusion.salir(recurso);
            }
        }

        actualizarEstado(pedido, EstadoPedido.STOCK_RESERVADO);

        // Pago
        BigDecimal total = items.stream()
            .map(i -> i.precioUnitario().multiply(BigDecimal.valueOf(i.cantidad())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        Mensaje pago = enviarYEsperar(pedido.id(), "pagos", Tipos.PAGO_AUTORIZAR, pedido.id().toString(),
            Map.of("monto", total, "metodo", pedido.metodoPago()),
            Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO);

        if (Tipos.PAGO_RECHAZADO.equals(pago.tipo())) {
            throw new RechazoException("pago rechazado: " + pago.datos().path("motivo").asText());
        }

        UUID pagoId = null;
        String pagoIdTexto = pago.datos().path("pagoId").asText();
        if (!pagoIdTexto.isEmpty()) {
            pagoId = UUID.fromString(pagoIdTexto);
        }

        actualizarEstado(pedido, EstadoPedido.PAGO_AUTORIZADO, pagoId, null, total);

        // Validacion: pedir decision a los 4 validadores (seccion 7.4)
        Map<String, Object> solicitud = Map.of(
            "items", items,
            "total", total,
            "montoCobrado", pago.datos().path("montoCobrado")
        );
        for (int i = 1; i <= 4; i++) {
            bus.enviarNodo("validacion-" + i, Tipos.VALIDACION_SOLICITAR, pedido.id().toString(), solicitud);
        }

        String decision = esperarDecision(pedido.id());
        if (!Tipos.APROBAR.equals(decision)) {
            throw new RechazoException("los validadores rechazaron");
        }

        actualizarEstado(pedido, EstadoPedido.VALIDADO);

        // Confirmar inventario (no cambia stock)
        enviarYEsperar(pedido.id(), "inventario", Tipos.INVENTARIO_CONFIRMAR, pedido.id().toString(), null,
            Tipos.INVENTARIO_CONFIRMADO);

        actualizarEstado(pedido, EstadoPedido.CONFIRMADO);
    }

    private void consultarStock(UUID pedidoId, Pedido.ItemPedido item) throws Exception {
        enviarYEsperar(pedidoId, "inventario", Tipos.INVENTARIO_CONSULTAR, pedidoId.toString(),
            Map.of("productoId", item.productoId()), Tipos.INVENTARIO_STOCK);
    }

    private void reservarStock(UUID pedidoId, Pedido.ItemPedido item) throws Exception {
        enviarYEsperar(pedidoId, "inventario", Tipos.INVENTARIO_RESERVAR, pedidoId.toString(),
            Map.of("productoId", item.productoId(), "cantidad", item.cantidad(), "disponibleVisto", item.cantidad()),
            Tipos.INVENTARIO_RESERVADO);
    }

    /** Espera hasta que 2 validadores distintos hayan decidido lo mismo. */
    private String esperarDecision(UUID pedidoId) throws Exception {
        Map<String, List<String>> votosPorDecision = new ConcurrentHashMap<>();
        while (true) {
            Mensaje m = esperarRespuesta(pedidoId.toString(), Tipos.VALIDACION_DECIDIDA);
            String decision = m.datos().path("decision").asText();
            String origen = m.origen();
            votosPorDecision.computeIfAbsent(decision, d -> new CopyOnWriteArrayList<>()).add(origen);
            long validadoresDistintos = votosPorDecision.getOrDefault(decision, List.of()).stream()
                .distinct().count();
            if (validadoresDistintos >= 2) {
                return decision;
            }
        }
    }

    /**
     * Envía un comando de negocio y espera su respuesta, con hasta MAX_REINTENTOS reintentos ante timeout.
     */
    private Mensaje enviarYEsperar(UUID pedidoId, String destino, String tipo, String correlacion,
                                   Object datos, String... tiposEsperados) throws Exception {
        int intento = 0;
        while (intento < MAX_REINTENTOS) {
            intento++;
            bus.enviarNegocio(destino, tipo, correlacion, datos);
            try {
                return esperarRespuesta(correlacion, tiposEsperados);
            } catch (TimeoutException e) {
                if (intento >= MAX_REINTENTOS) {
                    throw e;
                }
                // Reintentar el mismo comando
            }
        }
        throw new TimeoutException("agotados " + MAX_REINTENTOS + " reintentos para " + tipo);
    }

    /** Espera una respuesta de negocio para este pedido, con timeout de 5 segundos. */
    private Mensaje esperarRespuesta(String pedidoId, String... tiposEsperados) throws Exception {
        CompletableFuture<Mensaje> futuro = new CompletableFuture<>();
        respuestasPendientes.put(pedidoId, futuro);
        try {
            Mensaje m = futuro.get(TIEMPO_ESPERA.toMillis(), TimeUnit.MILLISECONDS);
            return m;
        } catch (TimeoutException e) {
            respuestasPendientes.remove(pedidoId, futuro);
            throw e;
        }
    }

    private void actualizarEstado(Pedido pedido, EstadoPedido estado) {
        actualizarEstado(pedido, estado, null, null, null);
    }

    private void actualizarEstado(Pedido pedido, EstadoPedido estado, UUID pagoId, String motivo, BigDecimal total) {
        repositorio.actualizarEstado(pedido.id(), estado, pedido.metodoPago(), pagoId, motivo, total);
        traza(pedido, estado, false);
    }

    /** Compensacion: libera stock y reembolsa pago si corresponde (seccion 8.1). */
    private void compensar(Pedido pedido) throws Exception {
        repositorio.actualizarEstado(pedido.id(), EstadoPedido.COMPENSANDO, null, null, null, null);
        traza(pedido, EstadoPedido.COMPENSANDO, false);

        for (Pedido.ItemPedido item : pedido.items()) {
            String recurso = "producto:" + item.productoId();
            exclusion.entrar(recurso, Duration.ofSeconds(10));
            try {
                bus.enviarNegocio("inventario", Tipos.INVENTARIO_LIBERAR, pedido.id().toString(),
                    Map.of("productoId", item.productoId()));
                esperarRespuesta(pedido.id().toString(), Tipos.INVENTARIO_LIBERADO);
            } finally {
                exclusion.salir(recurso);
            }
        }

        if (pedido.pagoId() != null) {
            bus.enviarNegocio("pagos", Tipos.PAGO_REEMBOLSAR, pedido.id().toString(),
                Map.of("pagoId", pedido.pagoId()));
            esperarRespuesta(pedido.id().toString(), Tipos.PAGO_REEMBOLSADO);
        }
    }

    private void traza(Pedido pedido, EstadoPedido estado, boolean retomado) {
        long totalMs = Duration.between(pedido.creadoEn(), Instant.now()).toMillis();
        bus.traza(Trazas.ESTADO_PEDIDO, pedido.id().toString(),
            new Trazas.EstadoPedido(estado.name(), yo, totalMs, retomado));
    }

    private static final class RechazoException extends Exception {
        RechazoException(String mensaje) {
            super(mensaje);
        }
    }
}
