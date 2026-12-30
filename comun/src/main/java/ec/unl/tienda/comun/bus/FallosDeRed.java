package ec.unl.tienda.comun.bus;

import java.util.function.DoubleSupplier;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Perdida y retraso que se provocan desde el panel con CTRL_RED. Solo tocan los mensajes de los
 * algoritmos (RA_*, BULLY_* y OM_*) que envia este proceso: asi se ve como los resuelve cada uno.
 */
public class FallosDeRed {

    private record Ajuste(double perdida, long retrasoMs) {
    }

    private final DoubleSupplier azar;
    private volatile Ajuste ajuste = new Ajuste(0, 0);

    public FallosDeRed() {
        this(() -> ThreadLocalRandom.current().nextDouble());
    }

    /** Con un azar propio, una prueba se puede repetir igual. Debe devolver valores en [0, 1). */
    public FallosDeRed(DoubleSupplier azar) {
        this.azar = azar;
    }

    public void configurar(double perdida, long retrasoMs) {
        if (!(perdida >= 0 && perdida <= 1) || retrasoMs < 0) {
            throw new IllegalArgumentException("perdida va de 0 a 1 y retrasoMs no puede ser negativo");
        }
        ajuste = new Ajuste(perdida, retrasoMs);
    }

    boolean afecta(String tipo) {
        return tipo.startsWith("RA_") || tipo.startsWith("BULLY_") || tipo.startsWith("OM_");
    }

    boolean sePierde() {
        double perdida = ajuste.perdida();
        return perdida > 0 && azar.getAsDouble() < perdida;
    }

    long retrasoMs() {
        return ajuste.retrasoMs();
    }
}
