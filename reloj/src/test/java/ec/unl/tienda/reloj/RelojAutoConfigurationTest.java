package ec.unl.tienda.reloj;

import ec.unl.tienda.comun.RelojLamport;
import ec.unl.tienda.comun.config.ProvisionalesAutoConfiguration;
import ec.unl.tienda.comun.provisional.RelojProvisional;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class RelojAutoConfigurationTest {

    @Test
    void relojRealSustituyeAlProvisional() {
        new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                ProvisionalesAutoConfiguration.class,
                RelojAutoConfiguration.class
            ))
            .run(context -> {
                assertThat(context)
                    .hasSingleBean(RelojLamport.class);

                assertThat(context.getBean(RelojLamport.class))
                    .isInstanceOf(RelojLamportImpl.class);

                assertThat(context)
                    .doesNotHaveBean(RelojProvisional.class);
            });
    }

    @Test
    void relojEsSingletonDentroDelProceso() {
        new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                RelojAutoConfiguration.class,
                ProvisionalesAutoConfiguration.class
            ))
            .run(context -> {
                var primero = context.getBean(RelojLamport.class);
                var segundo = context.getBean(RelojLamport.class);

                assertThat(primero).isSameAs(segundo);

                primero.evento();

                assertThat(segundo.actual()).isEqualTo(1);
            });
    }

    @Test
    void sinModuloRealSeConservaElProvisional() {
        new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                ProvisionalesAutoConfiguration.class
            ))
            .run(context -> {
                assertThat(context)
                    .hasSingleBean(RelojLamport.class);

                assertThat(context.getBean(RelojLamport.class))
                    .isInstanceOf(RelojProvisional.class);
            });
    }
}
