package ec.unl.tienda.pedidos.config;

import ec.unl.tienda.pedidos.repositorio.ItemPedidoRepositorio;
import ec.unl.tienda.pedidos.repositorio.PedidoRepositorio;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import javax.sql.DataSource;

/**
 * Configuracion de E3: repositorios de pedidos y transacciones.
 */
@Configuration
public class PedidoConfig {

    @Bean
    public JdbcTemplate jdbcTemplate(DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    @Bean
    public PedidoRepositorio pedidoRepositorio(JdbcTemplate jdbcTemplate, ItemPedidoRepositorio itemPedidoRepositorio) {
        return new PedidoRepositorio(jdbcTemplate, itemPedidoRepositorio);
    }

    @Bean
    public ItemPedidoRepositorio itemPedidoRepositorio(JdbcTemplate jdbcTemplate) {
        return new ItemPedidoRepositorio(jdbcTemplate);
    }

    @Bean
    public PlatformTransactionManager transactionManager(DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }
}
