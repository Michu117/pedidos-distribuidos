package ec.unl.tienda.comun.provisional;

import ec.unl.tienda.comun.Eleccion;
import java.util.OptionalInt;
import java.util.function.IntConsumer;

/** El coordinador es siempre el 4. Lo reemplaza E3 en {@code eleccion/}. */
public class EleccionProvisional implements Eleccion, PiezaSimulada {

    private static final int COORDINADOR = 4;

    private final int yo;

    public EleccionProvisional(int yo) {
        this.yo = yo;
    }

    @Override
    public OptionalInt coordinador() {
        return OptionalInt.of(COORDINADOR);
    }

    @Override
    public boolean soyCoordinador() {
        return yo == COORDINADOR;
    }

    @Override
    public void alCambiar(IntConsumer accion) {
        // Nunca cambia
    }
}
