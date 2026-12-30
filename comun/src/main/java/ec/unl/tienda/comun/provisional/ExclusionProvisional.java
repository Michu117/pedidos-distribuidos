package ec.unl.tienda.comun.provisional;

import ec.unl.tienda.comun.ExclusionMutua;
import java.time.Duration;

/** Deja pasar a todos. Se usa con MUTEX_MODE=ninguno, tambien para mostrar la sobreventa. */
public class ExclusionProvisional implements ExclusionMutua, PiezaSimulada {

    @Override
    public void entrar(String recurso, Duration limite) {
        // Sin espera: cualquiera entra
    }

    @Override
    public void salir(String recurso) {
        // Nada que soltar
    }
}
