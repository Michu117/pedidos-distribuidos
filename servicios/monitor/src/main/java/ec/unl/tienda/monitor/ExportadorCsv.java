package ec.unl.tienda.monitor;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
public class ExportadorCsv {

    public static final String CABECERA =
        "recibidoEn,id,tipo,origen,destino,lamport,"
        + "fechaHora,correlacion,datos";

    public String exportar(List<MensajeObservado> mensajes) {
        StringBuilder csv = new StringBuilder();

        csv.append(CABECERA).append("\r\n");

        for (MensajeObservado m : mensajes) {
            csv.append(
                Stream.of(
                    m.recibidoEn(),
                    m.id(),
                    m.tipo(),
                    m.origen(),
                    m.destino(),
                    m.lamport(),
                    m.fechaHora(),
                    m.correlacion(),
                    m.datos()
                )
                .map(ExportadorCsv::escapar)
                .collect(Collectors.joining(","))
            ).append("\r\n");
        }

        return csv.toString();
    }

    private static String escapar(Object valor) {
        if (valor == null) {
            return "";
        }

        String texto = valor.toString();

        if (texto.contains(",")
                || texto.contains("\"")
                || texto.contains("\n")
                || texto.contains("\r")) {

            return "\"" + texto.replace("\"", "\"\"") + "\"";
        }

        return texto;
    }
}
