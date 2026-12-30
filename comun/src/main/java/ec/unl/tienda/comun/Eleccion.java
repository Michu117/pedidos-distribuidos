package ec.unl.tienda.comun;

import java.util.OptionalInt;
import java.util.function.IntConsumer;

/** Quien coordina los nodos de Pedidos. La version real la escribe E3 en {@code eleccion/}. */
public interface Eleccion {

    OptionalInt coordinador();

    boolean soyCoordinador();

    void alCambiar(IntConsumer accion);
}
