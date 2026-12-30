package ec.unl.tienda.validacion;

import ec.unl.tienda.comun.Tipos;

/**
 * Cambia lo que envia este validador cuando se le ordena mentir. Se activa con TRAIDOR=true al
 * arrancar o con CTRL_TRAIDOR desde el panel. No toca lo que recibe ni lo que calcula.
 */
public class Traidor {

    private volatile boolean activo;

    public Traidor(boolean activo) {
        this.activo = activo;
    }

    public void activar(boolean activo) {
        this.activo = activo;
    }

    public boolean activo() {
        return activo;
    }

    /**
     * Valor que se envia al destinatario numero {@code posicion} (0, 1, 2) de una misma ronda. Un
     * leal dice la verdad. El traidor dice APROBAR a unos y RECHAZAR a otros.
     */
    public String decir(int posicion, String verdad) {
        if (!activo) {
            return verdad;
        }
        return posicion % 2 == 0 ? Tipos.RECHAZAR : Tipos.APROBAR;
    }
}
