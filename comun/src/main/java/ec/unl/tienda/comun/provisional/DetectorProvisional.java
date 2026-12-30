package ec.unl.tienda.comun.provisional;

import ec.unl.tienda.comun.DetectorCaidas;
import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntConsumer;

/**
 * Da por vivos a todos los nodos y nunca avisa de una caida. Como no espera latidos, el ingreso
 * esta terminado desde el principio. Lo reemplaza E3 en {@code eleccion/}.
 */
public class DetectorProvisional implements DetectorCaidas, PiezaSimulada {

    private final Set<Integer> otros;

    public DetectorProvisional(int yo, Collection<Integer> nodos) {
        TreeSet<Integer> sinMi = new TreeSet<>(nodos);
        sinMi.remove(yo);
        this.otros = Set.copyOf(sinMi);
    }

    @Override
    public Set<Integer> vivos() {
        return otros;
    }

    @Override
    public void alCaer(IntConsumer accion) {
        // Nadie cae
    }

    @Override
    public void alVolver(IntConsumer accion) {
        // Nadie vuelve
    }

    @Override
    public boolean ingresoTerminado() {
        return true;
    }
}
