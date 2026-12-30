package ec.unl.tienda.comun.provisional;

import ec.unl.tienda.comun.RelojLamport;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Contador que solo suma. NO es un reloj de Lamport: ignora la marca que llega, asi que no ordena
 * mensajes de procesos distintos. Lo reemplaza E1 en {@code reloj/}.
 */
public class RelojProvisional implements RelojLamport, PiezaSimulada {

    private final AtomicLong valor = new AtomicLong();

    @Override
    public long evento() {
        return valor.incrementAndGet();
    }

    @Override
    public long alRecibir(long remoto) {
        return valor.incrementAndGet();
    }

    @Override
    public void igualar(long remoto) {
        // No hace nada a proposito
    }

    @Override
    public long actual() {
        return valor.get();
    }
}
