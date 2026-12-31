package ec.unl.tienda.eleccion;

/** Nombres de los nodos de Pedidos: pedidos-3 es el nodo 3. */
final class Nodos {

    private static final String PREFIJO = "pedidos-";

    static String nombre(int nodo) {
        return PREFIJO + nodo;
    }

    /** Cualquier otro proceso da 0, que no es ningun nodo. */
    static int numero(String proceso) {
        return proceso.matches(PREFIJO + "\\d{1,4}") ? Integer.parseInt(proceso.substring(PREFIJO.length())) : 0;
    }

    private Nodos() {
    }
}
