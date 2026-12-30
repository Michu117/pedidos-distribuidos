package ec.unl.tienda.comun.config;

import static org.assertj.core.api.Assertions.assertThat;

import ec.unl.tienda.comun.DetectorCaidas;
import ec.unl.tienda.comun.Eleccion;
import ec.unl.tienda.comun.ExclusionMutua;
import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.provisional.ExclusionProvisional;
import ec.unl.tienda.comun.provisional.RelojDePrueba;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.convert.ApplicationConversionService;

class ProvisionalesAutoConfigurationTest {

    private final ApplicationContextRunner servicio = new ApplicationContextRunner()
            .withInitializer(c -> c.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance()))
            .withConfiguration(AutoConfigurations.of(ProvisionalesAutoConfiguration.class));
    private final ApplicationContextRunner pedidos = servicio
            .withPropertyValues("NODO_ID=2", "NODOS_PEDIDOS=1,2,3,4", "MUTEX_MODE=ninguno");

    @Test
    void pedidosRecibeLasCuatroProvisionales() {
        pedidos.run(c -> {
            assertThat(c).hasSingleBean(RelojProvisional.class).hasSingleBean(ExclusionProvisional.class);
            assertThat(c.getBean(DetectorCaidas.class).vivos()).containsExactlyInAnyOrder(1, 3, 4);
            assertThat(c.getBean(Eleccion.class).coordinador()).hasValue(4);
            assertThat(c.getBean(Eleccion.class).soyCoordinador()).isFalse();
        });
    }

    @Test
    void losDemasServiciosSoloRecibenElReloj() {
        servicio.run(c -> assertThat(c).hasSingleBean(RelojLamport.class)
                .doesNotHaveBean(DetectorCaidas.class).doesNotHaveBean(Eleccion.class)
                .doesNotHaveBean(ExclusionMutua.class));
    }

    @Test
    void laProvisionalDejaSuLugarALaReal() {
        pedidos.withBean(RelojLamport.class, RelojDePrueba::new)
                .run(c -> assertThat(c).hasSingleBean(RelojLamport.class).doesNotHaveBean(RelojProvisional.class));
    }

    @Test
    void conRicartNoSeUsaLaExclusionProvisional() {
        pedidos.withPropertyValues("MUTEX_MODE=ricart")
                .run(c -> assertThat(c).doesNotHaveBean(ExclusionProvisional.class));
    }
}
