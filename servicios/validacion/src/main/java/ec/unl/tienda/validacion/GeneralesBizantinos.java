package ec.unl.tienda.validacion;

import ec.unl.tienda.comun.Tipos;
import java.util.HashMap;
import java.util.Map;

/**
 * Generales bizantinos OM(1) visto desde un validador, para UN pedido (constitucion, seccion 7.4).
 *
 * <p>No envia mensajes ni mide tiempos: guarda lo que llega y calcula. De enviar, esperar 1,5 s por
 * ronda y publicar trazas se encarga {@link Validador}, que llama a estos metodos de uno en uno, asi
 * que aqui no hace falta candado.
 *
 * <p>El algoritmo corre cuatro veces a la vez, una con cada validador como general. Con 4 validadores
 * se tolera un traidor, porque 4 >= 3*1 + 1. Los valores son APROBAR y RECHAZAR.
 *
 * <p>Por que funciona, visto desde un leal:
 * <ul>
 *   <li>Si el general es leal, dijo lo mismo a todos. De los tres valores que se comparan, el traidor
 *       solo puede cambiar uno, el que el reenvia, y los otros dos ganan.
 *   <li>Si el general es el traidor, los tres tenientes son leales y se cuentan la verdad de lo que
 *       oyeron. Los tres comparan los mismos tres valores y llegan al mismo resultado.
 * </ul>
 */
public class GeneralesBizantinos {

    /** Quien reenvia y de que general habla: el mismo teniente reenvia algo de cada general. */
    private record Reenvio(int teniente, int general) {
    }

    private final int yo;
    private final int total;
    private String miVoto;
    /** Ronda 1: general -> lo que me dijo. */
    private final Map<Integer, String> directos = new HashMap<>();
    /** Ronda 2: (teniente, general) -> lo que el teniente dice que oyo del general. */
    private final Map<Reenvio, String> reenvios = new HashMap<>();

    /**
     * @param yo numero de este validador, de 1 a 4
     * @param total cuantos validadores hay (4)
     */
    public GeneralesBizantinos(int yo, int total) {
        this.yo = yo;
        this.total = total;
    }

    /** Guarda el voto propio. Es el valor de la corrida en que este validador es el general. */
    public void votar(String valor) {
        miVoto = valor;
    }

    /** Ronda 1: el general me dijo su valor. Cuenta solo el primero de cada general. */
    public void recibirValor(int general, String valor) {
        directos.putIfAbsent(general, valor);
    }

    /** Ronda 2: el teniente me cuenta que le dijo a el el general. Cuenta solo el primero de cada pareja. */
    public void recibirReenvio(int teniente, int general, String valor) {
        reenvios.putIfAbsent(new Reenvio(teniente, general), valor);
    }

    /** Lo que el general me dijo en la ronda 1, o null si no llego. Es lo que se reenvia. */
    public String valorDirecto(int general) {
        return directos.get(general);
    }

    /** Ya tengo el valor directo de los otros tres generales. */
    public boolean ronda1Completa() {
        return directos.size() == total - 1;
    }

    /** Ya tengo los seis reenvios: por cada uno de los otros tres generales, los de dos tenientes. */
    public boolean ronda2Completa() {
        return reenvios.size() == (total - 1) * (total - 2);
    }

    /**
     * Valor acordado para un general. Si soy yo, es mi voto. Si es otro, la mayoria entre su valor
     * directo y los dos reenviados.
     */
    public String acuerdo(int general) {
        if (general == yo) {
            return miVoto;
        }
        int aprueban = aprueba(directos.get(general));
        for (int teniente = 1; teniente <= total; teniente++) {
            if (teniente != yo && teniente != general) {
                aprueban += aprueba(reenvios.get(new Reenvio(teniente, general)));
            }
        }
        return mayoria(aprueban, total - 1);
    }

    /** Decision final: la mayoria entre los cuatro acuerdos. */
    public String decidir() {
        int aprueban = 0;
        for (int general = 1; general <= total; general++) {
            aprueban += aprueba(acuerdo(general));
        }
        return mayoria(aprueban, total);
    }

    /** 1 si es APROBAR. Lo que no llego es null y cuenta como RECHAZAR. */
    private static int aprueba(String valor) {
        return Tipos.APROBAR.equals(valor) ? 1 : 0;
    }

    /** Aprueba solo con mas de la mitad: el empate es RECHAZAR. */
    private static String mayoria(int aprueban, int votos) {
        return aprueban * 2 > votos ? Tipos.APROBAR : Tipos.RECHAZAR;
    }
}
