package ec.unl.tienda.inventario;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Atiende los comandos de Pedidos, de uno en uno y en orden de llegada. Un comando repetido recibe la
 * misma respuesta sin cambiar el stock otra vez. Primero se guarda y despues se responde.
 */
@Service
public class ServicioInventario {

    private final Bus bus;
    private final InventarioRepositorio inventario;
    private final Catalogo catalogo;

    public ServicioInventario(Bus bus, InventarioRepositorio inventario, Catalogo catalogo) {
        this.bus = bus;
        this.inventario = inventario;
        this.catalogo = catalogo;
        bus.escuchar(Tipos.INVENTARIO_CONSULTAR, this::consultar);
        bus.escuchar(Tipos.INVENTARIO_RESERVAR, this::reservar);
        bus.escuchar(Tipos.INVENTARIO_LIBERAR, this::liberar);
        bus.escuchar(Tipos.INVENTARIO_CONFIRMAR, this::confirmar);
    }

    /**
     * Lo disponible para ese pedido: cuenta tambien lo que el mismo ya tiene reservado. Asi, si otro
     * nodo lo retoma despues de reservar la ultima unidad, no lo rechaza por falta de stock.
     */
    private void consultar(Mensaje m) {
        long id = producto(m);
        Producto p = inventario.uno(id).orElse(null);
        int disponible = p == null ? 0 : p.disponible() + inventario.reservadoPor(m.correlacion(), id);
        responder(m, Tipos.INVENTARIO_STOCK, Map.of("productoId", id, "disponible", disponible,
                "precio", p == null ? BigDecimal.ZERO : p.precio()));
    }

    private void reservar(Mensaje m) {
        long id = producto(m);
        int cantidad = m.datos().path("cantidad").asInt();
        int visto = m.datos().path("disponibleVisto").asInt();
        int reservada = catalogo.cambiar(() -> inventario.reservar(m.correlacion(), id, cantidad, visto));
        responder(m, Tipos.INVENTARIO_RESERVADO, Map.of("productoId", id, "cantidad", reservada));
    }

    private void liberar(Mensaje m) {
        long id = producto(m);
        catalogo.cambiar(() -> {
            inventario.liberar(m.correlacion(), id);
            return null;
        });
        responder(m, Tipos.INVENTARIO_LIBERADO, Map.of("productoId", id));
    }

    private void confirmar(Mensaje m) {
        inventario.confirmar(m.correlacion());
        responder(m, Tipos.INVENTARIO_CONFIRMADO, null);
    }

    private void responder(Mensaje comando, String tipo, Object datos) {
        bus.enviarNegocio(comando.origen(), tipo, comando.correlacion(), datos);
    }

    private static long producto(Mensaje m) {
        return m.datos().path("productoId").asLong();
    }
}
