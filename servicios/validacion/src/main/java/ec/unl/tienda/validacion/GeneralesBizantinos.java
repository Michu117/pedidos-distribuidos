package ec.unl.tienda.validacion;

/**
 * Generales bizantinos OM(1) visto desde un validador, para UN pedido (constitucion, seccion 7.4).
 *
 * <p>ESTA CLASE LA ESCRIBE FABRICIO. No envia mensajes ni mide tiempos: solo guarda lo que llega y
 * calcula. De enviar, esperar 1,5 s por ronda y publicar trazas se encarga {@link Validador}, que
 * llama a estos metodos de uno en uno, asi que aqui no hace falta candado.
 *
 * <p>El algoritmo corre cuatro veces a la vez, una con cada validador como general. Los valores son
 * {@code Tipos.APROBAR} y {@code Tipos.RECHAZAR}.
 *
 * <p>Cuando este lista: quitar {@code @Disabled} de GeneralesBizantinosTest y de ValidadorTest.
 */
public class GeneralesBizantinos {

    /**
     * @param yo numero de este validador, de 1 a 4
     * @param total cuantos validadores hay (4)
     */
    public GeneralesBizantinos(int yo, int total) {
        // TODO Fabricio: que tiene que recordar el objeto entre una llamada y otra?
    }

    /** Guarda el voto propio. Es el valor de la corrida en que este validador es el general. */
    public void votar(String valor) {
        throw pendiente();
    }

    /**
     * Ronda 1: el general {@code general} me dijo directamente su valor.
     * Cuenta solo el primero de cada general; los repetidos se ignoran.
     * Puede llegar antes que mi propio voto.
     */
    public void recibirValor(int general, String valor) {
        throw pendiente();
    }

    /**
     * Ronda 2: el validador {@code teniente} me cuenta que valor le dijo a el {@code general}.
     * Cuenta solo el primero de cada pareja (teniente, general).
     * Puede llegar antes que el valor directo de ese general.
     */
    public void recibirReenvio(int teniente, int general, String valor) {
        throw pendiente();
    }

    /** Lo que {@code general} me dijo en la ronda 1, o {@code null} si no llego. Es lo que se reenvia. */
    public String valorDirecto(int general) {
        throw pendiente();
    }

    /** Verdadero cuando ya tengo el valor directo de los otros tres generales. */
    public boolean ronda1Completa() {
        throw pendiente();
    }

    /** Verdadero cuando ya tengo todos los reenvios: dos por cada uno de los otros tres generales. */
    public boolean ronda2Completa() {
        throw pendiente();
    }

    /**
     * Valor acordado para un general.
     * Si soy yo, es mi voto. Si es otro, la mayoria entre su valor directo y los dos reenviados.
     * Lo que no llego vale RECHAZAR.
     */
    public String acuerdo(int general) {
        throw pendiente();
    }

    /** Decision final: la mayoria entre los cuatro acuerdos. En empate, RECHAZAR. */
    public String decidir() {
        throw pendiente();
    }

    private static UnsupportedOperationException pendiente() {
        return new UnsupportedOperationException("Falta escribir GeneralesBizantinos");
    }
}
