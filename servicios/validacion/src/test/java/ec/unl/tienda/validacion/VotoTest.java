package ec.unl.tienda.validacion;

import static org.assertj.core.api.Assertions.assertThat;

import ec.unl.tienda.comun.bus.MensajeJson;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VotoTest {

    private static String votar(int cantidad, String precio, String total, String cobrado) {
        return Voto.calcular(MensajeJson.arbol(Map.of(
                "items", List.of(Map.of("productoId", 7, "cantidad", cantidad, "precioUnitario", new BigDecimal(precio))),
                "total", new BigDecimal(total), "montoCobrado", new BigDecimal(cobrado))));
    }

    @Test
    void apruebaCuandoTodoCuadra() {
        assertThat(votar(3, "0.10", "0.30", "0.30")).isEqualTo("APROBAR");
    }

    @Test
    void losDecimalesDeMasNoCambianElVoto() {
        assertThat(votar(2, "5.0", "10.00", "10")).isEqualTo("APROBAR");
    }

    @Test
    void rechazaSiAlgoNoCuadra() {
        assertThat(votar(2, "5.00", "10.00", "9.00")).as("se cobro de menos").isEqualTo("RECHAZAR");
        assertThat(votar(2, "5.00", "11.00", "11.00")).as("el total no es la suma").isEqualTo("RECHAZAR");
        assertThat(votar(0, "5.00", "0.00", "0.00")).as("cantidad cero").isEqualTo("RECHAZAR");
        assertThat(votar(-1, "5.00", "-5.00", "-5.00")).as("cantidad negativa").isEqualTo("RECHAZAR");
    }

    @Test
    void rechazaUnaSolicitudIncompleta() {
        assertThat(Voto.calcular(MensajeJson.arbol(null))).isEqualTo("RECHAZAR");
        assertThat(Voto.calcular(MensajeJson.arbol(Map.of("items", List.of(), "total", 0, "montoCobrado", 0))))
                .isEqualTo("RECHAZAR");
    }
}
