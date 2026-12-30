package ec.unl.tienda.validacion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/** El algoritmo solo, sin mensajes ni tiempos. Van en el orden en que conviene escribir los metodos. */
@Disabled("Quitar cuando Fabricio escriba GeneralesBizantinos")
class GeneralesBizantinosTest {

    private static final String SI = "APROBAR";
    private static final String NO = "RECHAZAR";

    /** Visto desde el validador 1: los otros son 2, 3 y 4. */
    private final GeneralesBizantinos uno = new GeneralesBizantinos(1, 4);

    // ---------------------------------------------------------------- 1. votar y recibirValor

    @Test
    void recuerdaLoQueDijoCadaGeneral() {
        uno.recibirValor(2, SI);
        uno.recibirValor(3, NO);
        assertThat(uno.valorDirecto(2)).isEqualTo(SI);
        assertThat(uno.valorDirecto(3)).isEqualTo(NO);
        assertThat(uno.valorDirecto(4)).as("todavia no llega").isNull();
    }

    @Test
    void cuentaSoloElPrimerValorDeCadaGeneral() {
        uno.recibirValor(2, SI);
        uno.recibirValor(2, NO);
        assertThat(uno.valorDirecto(2)).isEqualTo(SI);
    }

    // ---------------------------------------------------------------- 2. fin de cada ronda

    @Test
    void laRonda1TerminaConLosTresValores() {
        uno.votar(SI);
        uno.recibirValor(2, SI);
        uno.recibirValor(3, SI);
        uno.recibirValor(3, SI);
        assertThat(uno.ronda1Completa()).as("falta el 4; el repetido del 3 no cuenta").isFalse();
        uno.recibirValor(4, SI);
        assertThat(uno.ronda1Completa()).isTrue();
    }

    @Test
    void laRonda2TerminaConLosSeisReenvios() {
        uno.recibirReenvio(3, 2, SI);
        uno.recibirReenvio(4, 2, SI);
        uno.recibirReenvio(2, 3, SI);
        uno.recibirReenvio(4, 3, SI);
        uno.recibirReenvio(2, 4, SI);
        uno.recibirReenvio(2, 4, SI);
        assertThat(uno.ronda2Completa()).as("falta el del 3 sobre el 4").isFalse();
        uno.recibirReenvio(3, 4, SI);
        assertThat(uno.ronda2Completa()).isTrue();
    }

    // ---------------------------------------------------------------- 3. acuerdo por general

    @Test
    void elAcuerdoEsLaMayoriaEntreElDirectoYLosDosReenvios() {
        uno.recibirValor(2, SI);
        uno.recibirReenvio(3, 2, NO);
        uno.recibirReenvio(4, 2, SI);
        assertThat(uno.acuerdo(2)).isEqualTo(SI);

        uno.recibirValor(3, SI);
        uno.recibirReenvio(2, 3, NO);
        uno.recibirReenvio(4, 3, NO);
        assertThat(uno.acuerdo(3)).as("ganan los reenvios").isEqualTo(NO);
    }

    @Test
    void loQueNoLlegoValeRechazar() {
        uno.recibirValor(2, SI);
        assertThat(uno.acuerdo(2)).as("un SI contra dos que faltan").isEqualTo(NO);
        uno.recibirReenvio(3, 2, SI);
        assertThat(uno.acuerdo(2)).as("dos SI contra uno que falta").isEqualTo(SI);
        assertThat(uno.acuerdo(4)).as("no llego nada").isEqualTo(NO);
    }

    @Test
    void cuentaSoloElPrimerReenvioDeCadaTeniente() {
        uno.recibirValor(2, SI);
        uno.recibirReenvio(3, 2, NO);
        uno.recibirReenvio(3, 2, SI);
        assertThat(uno.acuerdo(2)).isEqualTo(NO);
    }

    @Test
    void miPropioAcuerdoEsMiVoto() {
        uno.votar(SI);
        assertThat(uno.acuerdo(1)).isEqualTo(SI);
    }

    @Test
    void elOrdenDeLlegadaNoImporta() {
        uno.recibirReenvio(3, 2, SI);
        uno.recibirReenvio(4, 2, NO);
        uno.recibirValor(2, SI);
        uno.votar(SI);
        assertThat(uno.acuerdo(2)).isEqualTo(SI);
    }

    // ---------------------------------------------------------------- 4. decision final

    private void todosDicen(int general, String valor) {
        uno.recibirValor(general, valor);
        IntStream.of(2, 3, 4).filter(t -> t != general).forEach(t -> uno.recibirReenvio(t, general, valor));
    }

    @Test
    void decidePorMayoriaDeLosCuatro() {
        uno.votar(SI);
        todosDicen(2, SI);
        todosDicen(3, SI);
        todosDicen(4, NO);
        assertThat(uno.decidir()).isEqualTo(SI);
    }

    @Test
    void enEmpateRechaza() {
        uno.votar(SI);
        todosDicen(2, SI);
        todosDicen(3, NO);
        todosDicen(4, NO);
        assertThat(uno.decidir()).isEqualTo(NO);
    }

    // ---------------------------------------------------------------- 5. todas las mentiras posibles

    /**
     * Prueba cada traidor con cada combinacion de lo que puede decir: 3 mensajes en la ronda 1 y 6
     * en la ronda 2, es decir 512 mentiras. Los tres leales deben decidir igual y acertar.
     */
    @Test
    void conUnTraidorLosLealesSiempreAciertan() {
        for (String correcto : List.of(SI, NO)) {
            for (int traidor = 1; traidor <= 4; traidor++) {
                for (int mentira = 0; mentira < 512; mentira++) {
                    assertThat(decisionesLeales(traidor, mentira, correcto))
                            .as("correcto %s, traidor %d, mentira %d", correcto, traidor, mentira)
                            .containsOnly(correcto).hasSize(3);
                }
            }
            assertThat(decisionesLeales(0, 0, correcto)).as("sin traidor").containsOnly(correcto).hasSize(4);
        }
    }

    /** Cada bit de {@code mentira} es lo que el traidor dice en uno de sus nueve mensajes. */
    private static List<String> decisionesLeales(int traidor, int mentira, String correcto) {
        GeneralesBizantinos[] v = new GeneralesBizantinos[5];
        IntStream.rangeClosed(1, 4).forEach(i -> {
            v[i] = new GeneralesBizantinos(i, 4);
            v[i].votar(correcto);
        });
        int bit = 0;
        for (int general = 1; general <= 4; general++) {
            for (int destino = 1; destino <= 4; destino++) {
                if (destino != general) {
                    String dicho = general == traidor ? (mentira >> bit++ & 1) == 1 ? SI : NO : correcto;
                    v[destino].recibirValor(general, dicho);
                }
            }
        }
        for (int teniente = 1; teniente <= 4; teniente++) {
            for (int general = 1; general <= 4; general++) {
                for (int destino = 1; destino <= 4; destino++) {
                    if (teniente != general && destino != teniente && destino != general) {
                        String dicho = teniente == traidor ? (mentira >> bit++ & 1) == 1 ? SI : NO
                                : v[teniente].valorDirecto(general);
                        v[destino].recibirReenvio(teniente, general, dicho);
                    }
                }
            }
        }
        List<String> decisiones = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            if (i != traidor) {
                assertThat(v[i].ronda1Completa()).isTrue();
                assertThat(v[i].ronda2Completa()).isTrue();
                decisiones.add(v[i].decidir());
            }
        }
        return decisiones;
    }
}
