package ec.unl.tienda.comun.web;

import org.springframework.http.HttpStatus;

/** Error que llega al navegador como {"error": codigo, "mensaje": texto}. */
public class ErrorApi extends RuntimeException {

    private final HttpStatus estado;
    private final String codigo;

    public ErrorApi(HttpStatus estado, String codigo, String mensaje) {
        super(mensaje);
        this.estado = estado;
        this.codigo = codigo;
    }

    public HttpStatus estado() {
        return estado;
    }

    public String codigo() {
        return codigo;
    }
}
