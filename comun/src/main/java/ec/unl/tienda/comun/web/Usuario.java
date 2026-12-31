package ec.unl.tienda.comun.web;

/** Quien hace la peticion, segun su sesion. */
public record Usuario(String nombre, String rol) {

    public static final String CLIENTE = "cliente";
    public static final String ADMIN = "admin";

    public boolean esAdmin() {
        return ADMIN.equals(rol);
    }
}
