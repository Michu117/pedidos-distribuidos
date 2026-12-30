package ec.unl.tienda.comun;

/** Nombres exactos de los mensajes (constitucion, secciones 5.3 a 5.5). */
public final class Tipos {

    // Negocio
    public static final String INVENTARIO_CONSULTAR = "INVENTARIO_CONSULTAR";
    public static final String INVENTARIO_STOCK = "INVENTARIO_STOCK";
    public static final String INVENTARIO_RESERVAR = "INVENTARIO_RESERVAR";
    public static final String INVENTARIO_RESERVADO = "INVENTARIO_RESERVADO";
    public static final String INVENTARIO_LIBERAR = "INVENTARIO_LIBERAR";
    public static final String INVENTARIO_LIBERADO = "INVENTARIO_LIBERADO";
    public static final String INVENTARIO_CONFIRMAR = "INVENTARIO_CONFIRMAR";
    public static final String INVENTARIO_CONFIRMADO = "INVENTARIO_CONFIRMADO";
    public static final String PAGO_AUTORIZAR = "PAGO_AUTORIZAR";
    public static final String PAGO_AUTORIZADO = "PAGO_AUTORIZADO";
    public static final String PAGO_RECHAZADO = "PAGO_RECHAZADO";
    public static final String PAGO_REEMBOLSAR = "PAGO_REEMBOLSAR";
    public static final String PAGO_REEMBOLSADO = "PAGO_REEMBOLSADO";
    public static final String VALIDACION_DECIDIDA = "VALIDACION_DECIDIDA";

    // Algoritmos
    public static final String LATIDO = "LATIDO";
    public static final String RA_REQUEST = "RA_REQUEST";
    public static final String RA_REPLY = "RA_REPLY";
    public static final String BULLY_ELECTION = "BULLY_ELECTION";
    public static final String BULLY_OK = "BULLY_OK";
    public static final String BULLY_COORDINATOR = "BULLY_COORDINATOR";
    public static final String VALIDACION_SOLICITAR = "VALIDACION_SOLICITAR";
    public static final String OM_VALOR = "OM_VALOR";
    public static final String OM_REENVIO = "OM_REENVIO";

    // Trazas y control
    public static final String TRAZA = "TRAZA";
    public static final String CTRL_RED = "CTRL_RED";
    public static final String CTRL_TRAIDOR = "CTRL_TRAIDOR";

    // Valores de una decision
    public static final String APROBAR = "APROBAR";
    public static final String RECHAZAR = "RECHAZAR";

    private Tipos() {
    }

    /** Los mensajes de control vienen del monitor, que no tiene reloj. */
    public static boolean esControl(String tipo) {
        return tipo.startsWith("CTRL_");
    }
}
