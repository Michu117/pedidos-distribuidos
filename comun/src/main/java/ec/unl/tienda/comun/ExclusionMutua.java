package ec.unl.tienda.comun;

import java.time.Duration;
import java.util.concurrent.TimeoutException;

/** Permiso para tocar un recurso, por ejemplo {@code producto:7}. La version real la escribe E2. */
public interface ExclusionMutua {

    /** Espera hasta tener el permiso. Se llama desde el hilo del pedido, nunca desde {@link Bus#escuchar}. */
    void entrar(String recurso, Duration limite) throws TimeoutException;

    /** Suelta el permiso. Va siempre en un {@code finally}. */
    void salir(String recurso);
}
