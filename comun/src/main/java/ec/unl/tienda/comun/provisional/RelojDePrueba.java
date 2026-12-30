package ec.unl.tienda.comun.provisional;

import ec.unl.tienda.comun.RelojLamport;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Un solo contador que comparten todos los nodos de una prueba con BusEnMemoria: se crea uno y se
 * pasa el mismo a cada nodo. Como es unico, toda marca es mayor que las anteriores. No sirve entre
 * procesos separados y no es un reloj de Lamport.
 */
public class RelojDePrueba implements RelojLamport {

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
        // El contador compartido ya vale al menos lo mismo
    }

    @Override
    public long actual() {
        return valor.get();
    }
}
