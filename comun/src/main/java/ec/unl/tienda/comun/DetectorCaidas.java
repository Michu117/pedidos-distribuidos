package ec.unl.tienda.comun;

import java.util.Set;
import java.util.function.IntConsumer;

/** Que nodos de Pedidos siguen vivos. La version real la escribe E3 en {@code eleccion/}. */
public interface DetectorCaidas {

    /** Los otros nodos vivos, sin contarse. */
    Set<Integer> vivos();

    void alCaer(IntConsumer accion);

    void alVolver(IntConsumer accion);

    /** Verdadero cuando paso el tiempo de ingreso (4 s despues de arrancar). */
    boolean ingresoTerminado();
}
