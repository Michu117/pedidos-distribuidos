package ec.unl.tienda.pedidos.procesador;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Eleccion;
import ec.unl.tienda.comun.ExclusionMutua;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.pedidos.repositorio.PedidoRepositorio;
import jakarta.annotation.PreDestroy;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Arranca cada {@link Compra} en su hilo virtual y, cada 2 s, busca pedidos sin terminar:
 * los que siguen a nombre de este nodo y nadie atiende, porque se reinicio, y, si es el coordinador,
 * los de los nodos caidos.
 */
@Service
public class ProcesadorCompra {

    private static final Logger log = LoggerFactory.getLogger(ProcesadorCompra.class);
    private static final long REVISION_MS = 2000;

    private final Bus bus;
    private final ExclusionMutua exclusion;
    private final PedidoRepositorio pedidos;
    private final Eleccion eleccion;
    private final DetectorCaidas detector;
    private final int yo;
    private final List<Integer> nodos;
    private final Buzones buzones;
    private final ScheduledExecutorService revision = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("recuperacion").factory());

    public ProcesadorCompra(Bus bus, ExclusionMutua exclusion, PedidoRepositorio pedidos, Eleccion eleccion,
                            DetectorCaidas detector, @Value("${NODO_ID}") int yo,
                            @Value("${NODOS_PEDIDOS}") List<Integer> nodos) {
        this.bus = bus;
        this.exclusion = exclusion;
        this.pedidos = pedidos;
        this.eleccion = eleccion;
        this.detector = detector;
        this.yo = yo;
        this.nodos = nodos;
        this.buzones = new Buzones(bus);
        revision.scheduleWithFixedDelay(this::revisar, REVISION_MS, REVISION_MS, TimeUnit.MILLISECONDS);
    }

    /** Empieza un pedido recien creado. */
    public void procesar(UUID pedido) {
        iniciar(pedido, false);
    }

    /** No hace nada si este nodo ya lo atiende. */
    private void iniciar(UUID pedido, boolean retomado) {
        BlockingQueue<Mensaje> buzon = buzones.abrir(pedido);
        if (buzon == null) {
            return;
        }
        Compra compra = new Compra(pedido, yo, retomado, buzon, bus, exclusion, pedidos, Compra.Tiempos.NORMALES);
        Thread.ofVirtual().name("pedido-" + pedido).start(() -> {
            try {
                compra.run();
            } catch (RuntimeException e) {
                // Al cerrar el buzon, la siguiente revision lo vuelve a intentar
                log.error("Pedido {}: fallo inesperado", pedido, e);
            } finally {
                buzones.cerrar(pedido);
            }
        });
    }

    private void revisar() {
        try {
            if (!detector.ingresoTerminado()) {
                return;
            }
            retomarMios();
            if (eleccion.soyCoordinador()) {
                Set<Integer> caidos = new HashSet<>(nodos);
                caidos.remove(yo);
                caidos.removeAll(detector.vivos());
                caidos.forEach(this::tomarDe);
            }
        } catch (RuntimeException e) {
            log.warn("No se pudo revisar los pedidos pendientes: {}", e.toString());
        }
    }

    private void retomarMios() {
        for (UUID pedido : pedidos.pendientesDe(yo)) {
            if (!buzones.abierto(pedido)) {
                log.info("Pedido {}: se retoma, estaba a nombre de este nodo", pedido);
                iniciar(pedido, true);
            }
        }
    }

    private void tomarDe(int caido) {
        for (UUID pedido : pedidos.pendientesDe(caido)) {
            if (pedidos.tomar(pedido, caido, yo)) {
                log.info("Pedido {}: se retoma, era de pedidos-{}", pedido, caido);
                iniciar(pedido, true);
            }
        }
    }

    @PreDestroy
    void cerrar() {
        revision.shutdownNow();
    }
}
