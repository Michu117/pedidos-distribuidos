package ec.unl.tienda.inventario;

import java.math.BigDecimal;

/** Un producto del catalogo. sobreventa: se reservaron mas unidades de las que habia al inicio. */
public record Producto(long id, String nombre, BigDecimal precio, int stockInicial, int disponible,
                       boolean sobreventa) {
}
