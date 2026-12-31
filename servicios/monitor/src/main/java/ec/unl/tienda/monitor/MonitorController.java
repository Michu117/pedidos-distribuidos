package ec.unl.tienda.monitor;

import com.fasterxml.jackson.databind.JsonNode;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.web.ErrorApi;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/monitor")
public class MonitorController {

    private final EstadoNodos estados;
    private final RegistroMensajes registro;
    private final ExportadorCsv exportador;
    private final Bus bus;

    public MonitorController(
            EstadoNodos estados,
            RegistroMensajes registro,
            ExportadorCsv exportador,
            Bus bus) {

        this.estados = estados;
        this.registro = registro;
        this.exportador = exportador;
        this.bus = bus;
    }

    @GetMapping("/nodos")
    public List<EstadoNodos.Nodo> nodos() {
        return estados.listar();
    }

    @PostMapping("/fallas")
    public ResponseEntity<Void> fallas(
            @RequestBody JsonNode solicitud) {

        if (solicitud == null || !solicitud.isObject()) {
            throw invalida("Se requiere un objeto JSON");
        }

        String proceso = solicitud.path("proceso").asText();
        String tipo = solicitud.path("tipo").asText();

        boolean existe = estados.listar().stream()
            .anyMatch(n -> n.proceso().equals(proceso));

        if (!existe) {
            throw invalida("Proceso desconocido");
        }

        JsonNode datos = solicitud.has("datos")
            ? solicitud.path("datos")
            : solicitud;

        if (!datos.isObject()) {
            throw invalida("Los datos deben ser un objeto JSON");
        }

        switch (tipo) {
            case Tipos.CTRL_RED -> {
                JsonNode perdida = datos.path("perdida");
                JsonNode retraso = datos.path("retrasoMs");

                if (!perdida.isNumber()
                        || !Double.isFinite(perdida.asDouble())
                        || perdida.asDouble() < 0
                        || perdida.asDouble() > 1) {

                    throw invalida("perdida debe estar entre 0 y 1");
                }

                if (!retraso.isIntegralNumber()
                        || !retraso.canConvertToLong()
                        || retraso.asLong() < 0) {

                    throw invalida(
                        "retrasoMs debe ser un entero no negativo"
                    );
                }

                bus.enviarNodo(
                    proceso,
                    Tipos.CTRL_RED,
                    null,
                    Map.of(
                        "perdida", perdida.asDouble(),
                        "retrasoMs", retraso.asLong()
                    )
                );
            }

            case Tipos.CTRL_TRAIDOR -> {
                if (!proceso.startsWith("validacion-")) {
                    throw invalida(
                        "CTRL_TRAIDOR solo admite validadores"
                    );
                }

                JsonNode activo = datos.path("activo");

                if (!activo.isBoolean()) {
                    throw invalida("activo debe ser booleano");
                }

                bus.enviarNodo(
                    proceso,
                    Tipos.CTRL_TRAIDOR,
                    null,
                    Map.of("activo", activo.asBoolean())
                );
            }

            default -> throw invalida(
                "Tipo de control desconocido"
            );
        }

        return ResponseEntity.accepted().build();
    }

    @GetMapping(value = "/exportar", produces = "text/csv")
    public ResponseEntity<String> exportar(
            @RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta,
            @RequestParam(required = false) String correlacion) {

        Instant inicio = interpretarFecha(desde);
        Instant fin = interpretarFecha(hasta);

        if (inicio != null && fin != null
                && inicio.isAfter(fin)) {

            throw invalida("desde no puede ser posterior a hasta");
        }

        String csv = exportador.exportar(
            registro.filtrar(inicio, fin, correlacion)
        );

        return ResponseEntity.ok()
            .contentType(
                MediaType.parseMediaType("text/csv;charset=UTF-8")
            )
            .header(
                HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"mensajes-monitor.csv\""
            )
            .body(csv);
    }

    private Instant interpretarFecha(String fecha) {
        if (fecha == null || fecha.isBlank()) {
            return null;
        }

        try {
            return Instant.parse(fecha);
        } catch (DateTimeParseException e) {
            throw invalida("Fecha invalida: use formato ISO-8601");
        }
    }

    private ErrorApi invalida(String mensaje) {
        return new ErrorApi(
            HttpStatus.BAD_REQUEST,
            "PETICION_INVALIDA",
            mensaje
        );
    }
}
