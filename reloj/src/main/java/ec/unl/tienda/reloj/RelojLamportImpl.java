package ec.unl.tienda.reloj;

import ec.unl.tienda.comun.RelojLamport;
import java.util.concurrent.atomic.AtomicLong;

public class RelojLamportImpl implements RelojLamport {

    private final AtomicLong contador = new AtomicLong(0);

    @Override
    public long evento() {
        return contador.incrementAndGet();
    }

    @Override
    public long alRecibir(long remoto) {
        return contador.updateAndGet(
            local -> Math.max(local, remoto) + 1
        );
    }

    @Override
    public void igualar(long remoto) {
        contador.accumulateAndGet(remoto, Math::max);
    }

    @Override
    public long actual() {
        return contador.get();
    }
}
