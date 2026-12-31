package ec.unl.tienda.pedidos.procesador;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Eleccion;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * E3: procesa un pedido por los estados de la constitucion (seccion 8.1) y recupera pedidos de
 * nodos caidos (seccion 7.3).
 *
 * <p>RECIBIDO -> STOCK_RESERVADO -> PAGO_AUTORIZADO -> VALIDADO -> CONFIRMADO.
 * Cualquier fallo lleva a COMPENSANDO -> RECHAZADO. El estado se guarda antes de enviar el siguiente
 * comando. Cada pedido corre en su propio hilo virtual.
 *
 * <p>Isaac: esta es la primera versión base del procesador y la recuperacion. Revisala, ajustala
 * y hazla tuya. Los nombres de mensajes, campos y rutas son exactamente los de la constitucion
 * seccion 5, 7 y 8.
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

    /** Para recuperacion: solo el coordinador toma pedidos de nodos caidos. */
    private final Eleccion eleccion;
    private final DetectorCaidas detector;
    private final List<Integer> todosLosNodos;
    private final ScheduledExecutorService recuperacionTimer;

    public ProcesadorCompra(Bus bus, ExclusionMutua exclusion, PedidoRepositorio repositorio,
                            Eleccion eleccion, DetectorCaidas detector,
                            @Value("${NODO_ID}") int yo,
                            @Value("${NODOS_PEDIDOS}") List<Integer> todosLosNodos) {
        this.bus = bus;
        this.exclusion = exclusion;
        this.repositorio = repositorio;
        this.eleccion = eleccion;
        this.detector = detector;
        this.yo = yo;
        this.todosLosNodos = todosLosNodos;
        this.recuperacionTimer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "recuperacion-" + yo);
            t.setDaemon(true);
            return t;
        });

        // Listeners para respuestas de negocio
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

        // Al caer un nodo, si soy coordinador, tomo sus pedidos enseguida
        detector.alCaer((nodoCaido) -> {
            if (eleccion.soyCoordinador()) {
                recuperarPedidosDeNodo(nodoCaido);
            }
        });

        // Timer cada 2 s: si soy coordinador, reviso nodos caidos y tomo sus pedidos
        recuperacionTimer.scheduleAtFixedRate(this::recuperarSiSoyCoordinador, 2, 2, TimeUnit.SECONDS);
    }

    /** Inicia el procesamiento de un pedido nuevo en su propio hilo virtual. */
    public void procesar(Pedido pedido) {
        Thread.ofVirtual().name("pedido-" + pedido.id()).start(() -> {
            try {
                avanzar(pedido, false);
            } catch (Exception e) {
                try { compensar(pedido); } catch (Exception ex) { /* ignorar */ }
                repositorio.actualizarEstado(pedido.id(), EstadoPedido.RECHAZADO,
                    pedido.metodoPago(), null, e.getMessage(), null);
                traza(pedido, EstadoPedido.RECHAZADO, false);
            }
        });
    }

    /** Reanuda un pedido retomado de un nodo caido, en su propio hilo virtual. */
    public void reanudar(Pedido pedido) {
        Thread.ofVirtual().name("pedido-retomado-" + pedido.id()).start(() -> {
            try {
                avanzar(pedido, true);
            } catch (Exception e) {
                try { compensar(pedido); } catch (Exception ex) { /* ignorar */ }
                repositorio.actualizarEstado(pedido.id(), EstadoPedido.RECHAZADO,
                    pedido.metodoPago(), null, e.getMessage(), null);
                traza(pedido, EstadoPedido.RECHAZADO, true);
            }
        });
    }

    /** Avance del pedido desde su estado actual hasta CONFIRMADO o RECHAZADO. */
    private void avanzar(Pedido pedido, boolean retomado) throws Exception {
        EstadoPedido estado = pedido.estado();

        if (estado == EstadoPedido.RECIBIDO) {
            traza(pedido, EstadoPedido.RECIBIDO, retomado);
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

            actualizarEstado(pedido, EstadoPedido.STOCK_RESERVADO, retomado);
            estado = EstadoPedido.STOCK_RESERVADO;
        }

        if (estado == EstadoPedido.STOCK_RESERVADO) {
            // Pago
            BigDecimal total = pedido.items().stream()
                .map(i -> i.precioUnitario().multiply(BigDecimal.valueOf(i.cantidad())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

            Mensaje pago = enviarYEsperar(pedido.id(), "pagos", Tipos.PAGO_AUTORIZAR,
                pedido.id().toString(),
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

            actualizarEstado(pedido, EstadoPedido.PAGO_AUTORIZADO, pagoId, null, total, retomado);
            estado = EstadoPedido.PAGO_AUTORIZADO;
        }

        if (estado == EstadoPedido.PAGO_AUTORIZADO) {
            // Validacion: pedir decision a los 4 validadores (seccion 7.4)
            BigDecimal total = pedido.items().stream()
                .map(i -> i.precioUnitario().multiply(BigDecimal.valueOf(i.cantidad())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

            // Necesitamos el pagoId y montoCobrado; los pedimos de nuevo si no los tenemos
            UUID pagoId = pedido.pagoId();
            String montoCobradoTexto = null;
            if (pagoId == null) {
                // Si no sabemos el pagoId, pedimos autorizacion de nuevo (idempotente en Pagos)
                Mensaje pago = enviarYEsperar(pedido.id(), "pagos", Tipos.PAGO_AUTORIZAR,
                    pedido.id().toString(),
                    Map.of("monto", total, "metodo", pedido.metodoPago()),
                    Tipos.PAGO_AUTORIZADO, Tipos.PAGO_RECHAZADO);
                if (Tipos.PAGO_RECHAZADO.equals(pago.tipo())) {
                    throw new RechazoException("pago rechazado: " + pago.datos().path("motivo").asText());
                }
                String texto = pago.datos().path("pagoId").asText();
                if (!texto.isEmpty()) {
                    pagoId = UUID.fromString(texto);
                }
                montoCobradoTexto = pago.datos().path("montoCobrado").asText();
            }

            Map<String, Object> solicitud = Map.of(
                "items", pedido.items(),
                "total", total,
                "montoCobrado", montoCobradoTexto != null
                    ? new java.math.BigDecimal(montoCobradoTexto)
                    : total
            );
            for (int i = 1; i <= 4; i++) {
                bus.enviarNodo("validacion-" + i, Tipos.VALIDACION_SOLICITAR, pedido.id().toString(), solicitud);
            }

            String decision = esperarDecision(pedido.id());
            if (!Tipos.APROBAR.equals(decision)) {
                throw new RechazoException("los validadores rechazaron");
            }

            actualizarEstado(pedido, EstadoPedido.VALIDADO, null, null, total, retomado);
            estado = EstadoPedido.VALIDADO;
        }

        if (estado == EstadoPedido.VALIDADO) {
            // Confirmar inventario (no cambia stock)
            enviarYEsperar(pedido.id(), "inventario", Tipos.INVENTARIO_CONFIRMAR,
                pedido.id().toString(), null, Tipos.INVENTARIO_CONFIRMADO);
            actualizarEstado(pedido, EstadoPedido.CONFIRMADO, null, null, null, retomado);
        }

        // COMPENSANDO -> continuar compensacion
        if (estado == EstadoPedido.COMPENSANDO) {
            compensar(pedido);
            repositorio.actualizarEstado(pedido.id(), EstadoPedido.RECHAZADO,
                pedido.metodoPago(), null, "recuperacion: compensacion terminada", null);
            traza(pedido, EstadoPedido.RECHAZADO, retomado);
        }
    }

    /** Cada 2 s: si soy coordinador, tomo pedidos de nodos caidos (seccion 7.3). */
    private void recuperarSiSoyCoordinador() {
        if (!eleccion.soyCoordinador()) {
            return;
        }
        Set<Integer> caidos = new java.util.HashSet<>(todosLosNodos);
        caidos.remove(yo);
        caidos.removeAll(detector.vivos());
        for (int caido : caidos) {
            recuperarPedidosDeNodo(caido);
        }
    }

    /** Toma los pedidos sin terminar de un nodo caido y los reanuda en este nodo. */
    private void recuperarPedidosDeNodo(int nodoCaido) {
        List<Pedido> pendientes = repositorio.pedidosDeNodo(nodoCaido).stream()
            .filter(p -> p.estado() != EstadoPedido.CONFIRMADO && p.estado() != EstadoPedido.RECHAZADO)
            .toList();
        for (Pedido p : pendientes) {
            int filasCambiadas = repositorio.asignarNodoResponsable(p.id(), nodoCaido, yo);
            if (filasCambiadas == 1) {
                // Ganamos la carrera: este nodo ahora es responsable
                reanudar(p);
            }
            // Si filasCambiadas == 0, otro nodo ya lo tomo
        }
    }

    /** Un nodo que vuelve retoma los pedidos que todavia están a su nombre (seccion 7.3). */
    public void retomarPedidosDeNodoVolvio(int nodoQueVuelve) {
        if (nodoQueVuelve != yo) {
            return;
        }
        List<Pedido> mios = repositorio.pedidosDeNodo(yo).stream()
            .filter(p -> p.estado() != EstadoPedido.CONFIRMADO && p.estado() != EstadoPedido.RECHAZADO)
            .toList();
        for (Pedido p : mios) {
            reanudar(p);
        }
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
            }
        }
        throw new TimeoutException("agotados " + MAX_REINTENTOS + " reintentos para " + tipo);
    }

    /** Espera una respuesta de negocio para este pedido, con timeout de 5 segundos. */
    private Mensaje esperarRespuesta(String pedidoId, String... tiposEsperados) throws Exception {
        CompletableFuture<Mensaje> futuro = new CompletableFuture<>();
        respuestasPendientes.put(pedidoId, futuro);
        try {
            return futuro.get(TIEMPO_ESPERA.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            respuestasPendientes.remove(pedidoId, futuro);
            throw e;
        }
    }

    private void actualizarEstado(Pedido pedido, EstadoPedido estado) {
        actualizarEstado(pedido, estado, null, null, null, false);
    }

    private void actualizarEstado(Pedido pedido, EstadoPedido estado, boolean retomado) {
        actualizarEstado(pedido, estado, null, null, null, retomado);
    }

    private void actualizarEstado(Pedido pedido, EstadoPedido estado, UUID pagoId, String motivo,
                                  BigDecimal total, boolean retomado) {
        repositorio.actualizarEstado(pedido.id(), estado, pedido.metodoPago(), pagoId, motivo, total);
        traza(pedido, estado, retomado);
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
