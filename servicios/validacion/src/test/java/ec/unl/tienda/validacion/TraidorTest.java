package ec.unl.tienda.validacion;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TraidorTest {

    @Test
    void unLealDiceLaVerdadATodos() {
        Traidor leal = new Traidor(false);
        assertThat(leal.decir(0, "APROBAR")).isEqualTo("APROBAR");
        assertThat(leal.decir(1, "RECHAZAR")).isEqualTo("RECHAZAR");
    }

    @Test
    void elTraidorDiceCosasDistintasDentroDeUnaRonda() {
        Traidor traidor = new Traidor(true);
        for (String verdad : new String[] {"APROBAR", "RECHAZAR"}) {
            // La ronda 2 tiene dos destinatarios: ya con dos hay contradiccion
            assertThat(traidor.decir(0, verdad)).isNotEqualTo(traidor.decir(1, verdad));
        }
    }

    @Test
    void sePuedeActivarYDesactivar() {
        Traidor traidor = new Traidor(false);
        traidor.activar(true);
        assertThat(traidor.activo()).isTrue();
        traidor.activar(false);
        assertThat(traidor.decir(0, "APROBAR")).isEqualTo("APROBAR");
    }
}
