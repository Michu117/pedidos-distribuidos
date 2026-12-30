package ec.unl.tienda.comun.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Todos los errores salen como {"error": "CODIGO", "mensaje": "texto"}. */
@RestControllerAdvice
public class ManejadorErrores {

    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);

    @ExceptionHandler(ErrorApi.class)
    public ResponseEntity<Map<String, String>> propio(ErrorApi e) {
        return cuerpo(e.estado(), e.codigo(), e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> ilegible(HttpMessageNotReadableException e) {
        return cuerpo(HttpStatus.BAD_REQUEST, "PETICION_INVALIDA", "El cuerpo de la peticion no es valido");
    }

    @ExceptionHandler(AmqpException.class)
    public ResponseEntity<Map<String, String>> sinRabbit(AmqpException e) {
        log.error("Sin RabbitMQ", e);
        return cuerpo(HttpStatus.SERVICE_UNAVAILABLE, "SERVICIO_NO_DISPONIBLE", "No hay conexion con RabbitMQ");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> otro(Exception e) {
        // Ruta inexistente, metodo no permitido, falta un encabezado: Spring ya trae el estado HTTP
        if (e instanceof ErrorResponse conEstado) {
            HttpStatusCode estado = conEstado.getStatusCode();
            String codigo = estado.value() == 404 ? "NO_ENCONTRADO" : "PETICION_INVALIDA";
            return cuerpo(estado, codigo, String.valueOf(conEstado.getBody().getDetail()));
        }
        log.error("Error interno", e);
        return cuerpo(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Error interno del servicio");
    }

    private static ResponseEntity<Map<String, String>> cuerpo(HttpStatusCode estado, String codigo, String mensaje) {
        Map<String, String> cuerpo = new LinkedHashMap<>();
        cuerpo.put("error", codigo);
        cuerpo.put("mensaje", mensaje);
        return ResponseEntity.status(estado).body(cuerpo);
    }
}
