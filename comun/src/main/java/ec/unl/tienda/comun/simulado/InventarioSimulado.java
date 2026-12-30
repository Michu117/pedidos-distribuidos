package ec.unl.tienda.comun.simulado;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.provisional.PiezaSimulada;
import java.math.BigDecimal;
import java.util.Map;

/** Siempre hay stock. Responde a los cuatro comandos sin guardar nada. Lo reemplaza E2. */
public class InventarioSimulado implements PiezaSimulada {

    public static final int DISPONIBLE = 100;
    public static final BigDecimal PRECIO = new BigDecimal("10.00");

    private final Bus bus;

    public InventarioSimulado(Bus bus) {
        this.bus = bus;
        bus.escuchar(Tipos.INVENTARIO_CONSULTAR, m -> responder(m, Tipos.INVENTARIO_STOCK,
                Map.of("productoId", producto(m), "disponible", DISPONIBLE, "precio", PRECIO)));
        bus.escuchar(Tipos.INVENTARIO_RESERVAR, m -> responder(m, Tipos.INVENTARIO_RESERVADO,
                Map.of("productoId", producto(m), "cantidad", m.datos().path("cantidad").asInt())));
        bus.escuchar(Tipos.INVENTARIO_LIBERAR, m -> responder(m, Tipos.INVENTARIO_LIBERADO,
                Map.of("productoId", producto(m))));
        bus.escuchar(Tipos.INVENTARIO_CONFIRMAR, m -> responder(m, Tipos.INVENTARIO_CONFIRMADO, null));
    }

    private void responder(Mensaje comando, String tipo, Object datos) {
        bus.enviarNegocio(comando.origen(), tipo, comando.correlacion(), datos);
    }

    private static long producto(Mensaje m) {
        return m.datos().path("productoId").asLong();
    }
}
