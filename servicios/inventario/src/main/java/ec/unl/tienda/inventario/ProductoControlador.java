package ec.unl.tienda.inventario;

import ec.unl.tienda.comun.web.ErrorApi;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Catalogo y reinicio de un producto (constitucion, seccion 9). */
@RestController
public class ProductoControlador {

    public record Reinicio(Integer stock) {
    }

    private final Catalogo catalogo;
    private final InventarioRepositorio inventario;

    public ProductoControlador(Catalogo catalogo, InventarioRepositorio inventario) {
        this.catalogo = catalogo;
        this.inventario = inventario;
    }

    @GetMapping("/api/productos")
    public List<Producto> listar() {
        return catalogo.listar();
    }

    /** Solo para preparar una prueba, sin pedidos en curso: tambien borra las reservas del producto. */
    @PostMapping("/api/productos/{id}/reiniciar")
    public Producto reiniciar(@PathVariable long id, @RequestBody Reinicio cuerpo) {
        if (cuerpo.stock() == null || cuerpo.stock() < 0) {
            throw new ErrorApi(HttpStatus.BAD_REQUEST, "PETICION_INVALIDA", "Falta stock, un numero desde 0");
        }
        if (!catalogo.cambiar(() -> inventario.reiniciar(id, cuerpo.stock()))) {
            throw new ErrorApi(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", "No existe el producto " + id);
        }
        return inventario.uno(id).orElseThrow();
    }
}
