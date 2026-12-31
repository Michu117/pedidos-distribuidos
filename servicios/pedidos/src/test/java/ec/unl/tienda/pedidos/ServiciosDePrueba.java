package ec.unl.tienda.pedidos;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Inventario, Pagos y Validacion para las pruebas: recuerdan lo que hicieron y pueden fallar. */
class ServiciosDePrueba {

    static final BigDecimal PRECIO = new BigDecimal("12.50");

    volatile int stock;
    volatile String decision;
    /** Tipos de comando que se dejan sin respuesta, como si el servicio estuviera caido. */
    final Set<String> mudos = ConcurrentHashMap.newKeySet();
    final Map<String, Integer> reservas = new ConcurrentHashMap<>();
    final Map<String, String> pagos = new ConcurrentHashMap<>();
    final Set<String> reembolsos = ConcurrentHashMap.newKeySet();
    final List<Mensaje> comandos = new CopyOnWriteArrayList<>();

    ServiciosDePrueba(BusEnMemoria.Red red) {
        limpiar();
        BusEnMemoria inventario = red.nodo("inventario", new RelojProvisional());
        atender(inventario, Tipos.INVENTARIO_CONSULTAR, m -> responder(inventario, m, Tipos.INVENTARIO_STOCK,
                Map.of("productoId", producto(m), "disponible", stock + reservas.getOrDefault(clave(m), 0),
                        "precio", PRECIO)));
        atender(inventario, Tipos.INVENTARIO_RESERVAR, m -> {
            int cantidad = m.datos().path("cantidad").asInt();
            if (reservas.putIfAbsent(clave(m), cantidad) == null) {
                stock = m.datos().path("disponibleVisto").asInt() - cantidad;
            }
            responder(inventario, m, Tipos.INVENTARIO_RESERVADO, Map.of("productoId", producto(m), "cantidad", cantidad));
        });
        atender(inventario, Tipos.INVENTARIO_LIBERAR, m -> {
            Integer habia = reservas.remove(clave(m));
            stock += habia == null ? 0 : habia;
            responder(inventario, m, Tipos.INVENTARIO_LIBERADO, Map.of("productoId", producto(m)));
        });
        atender(inventario, Tipos.INVENTARIO_CONFIRMAR, m ->
                responder(inventario, m, Tipos.INVENTARIO_CONFIRMADO, null));

        BusEnMemoria caja = red.nodo("pagos", new RelojProvisional());
        atender(caja, Tipos.PAGO_AUTORIZAR, m -> {
            if (m.datos().path("metodo").asText().equals("tarjeta-rechazada")) {
                responder(caja, m, Tipos.PAGO_RECHAZADO, Map.of("motivo", "La tarjeta fue rechazada"));
            } else {
                String pago = pagos.computeIfAbsent(m.correlacion(), p -> UUID.randomUUID().toString());
                responder(caja, m, Tipos.PAGO_AUTORIZADO,
                        Map.of("pagoId", pago, "montoCobrado", m.datos().path("monto").decimalValue()));
            }
        });
        atender(caja, Tipos.PAGO_REEMBOLSAR, m -> {
            reembolsos.add(m.datos().path("pagoId").asText());
            responder(caja, m, Tipos.PAGO_REEMBOLSADO, Map.of("pagoId", m.datos().path("pagoId").asText()));
        });

        for (int i = 1; i <= 4; i++) {
            BusEnMemoria validador = red.nodo("validacion-" + i, new RelojProvisional());
            atender(validador, Tipos.VALIDACION_SOLICITAR, m -> responder(validador, m, Tipos.VALIDACION_DECIDIDA,
                    Map.of("decision", decision, "votos", Map.of())));
        }
    }

    void limpiar() {
        stock = 10;
        decision = Tipos.APROBAR;
        mudos.clear();
        reservas.clear();
        pagos.clear();
        reembolsos.clear();
        comandos.clear();
    }

    long cuantos(String tipo, String pedido) {
        return comandos.stream().filter(m -> m.tipo().equals(tipo) && m.correlacion().equals(pedido)).count();
    }

    private void atender(BusEnMemoria bus, String tipo, java.util.function.Consumer<Mensaje> accion) {
        bus.escuchar(tipo, m -> {
            comandos.add(m);
            if (!mudos.contains(tipo)) {
                synchronized (this) {
                    accion.accept(m);
                }
            }
        });
    }

    private static void responder(BusEnMemoria bus, Mensaje m, String tipo, Object datos) {
        bus.enviarNegocio(m.origen(), tipo, m.correlacion(), datos);
    }

    private static String clave(Mensaje m) {
        return m.correlacion() + "/" + producto(m);
    }

    private static long producto(Mensaje m) {
        return m.datos().path("productoId").asLong();
    }
}
