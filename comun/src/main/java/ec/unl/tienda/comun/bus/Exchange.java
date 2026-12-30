package ec.unl.tienda.comun.bus;

/** Los cuatro exchanges, de tipo topic (constitucion, seccion 5.2). */
public enum Exchange {
    NEGOCIO("tienda.negocio"),
    NODOS("tienda.nodos"),
    TRAZAS("tienda.trazas"),
    CONTROL("tienda.control");

    private final String nombre;

    Exchange(String nombre) {
        this.nombre = nombre;
    }

    public String nombre() {
        return nombre;
    }

    /** La clave de ruteo es el destino con punto: pedidos-2 pasa a pedidos.2. */
    public static String clave(String proceso) {
        return proceso.replace('-', '.');
    }
}
