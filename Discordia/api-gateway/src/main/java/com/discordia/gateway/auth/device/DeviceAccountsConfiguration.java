package com.discordia.gateway.auth.device;

import io.r2dbc.pool.ConnectionPool;
import io.r2dbc.pool.ConnectionPoolConfiguration;
import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactoryOptions;
import java.time.Duration;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "ACCOUNT_SWITCHER_ENABLED", havingValue = "true")
class DeviceAccountsConfiguration {

  @Bean(destroyMethod = "dispose")
  ConnectionPool deviceAccountsPool(
      @Value("${DEVICE_ACCOUNTS_JDBC_URL}") String jdbcUrl,
      @Value("${DEVICE_ACCOUNTS_R2DBC_URL}") String r2dbcUrl,
      @Value("${DEVICE_ACCOUNTS_DB_USERNAME}") String username,
      @Value("${DEVICE_ACCOUNTS_DB_PASSWORD}") String password) {
    Flyway.configure().dataSource(jdbcUrl, username, password).load().migrate();

    var options =
        ConnectionFactoryOptions.parse(r2dbcUrl)
            .mutate()
            .option(ConnectionFactoryOptions.USER, username)
            .option(ConnectionFactoryOptions.PASSWORD, password)
            .build();
    var configuration =
        ConnectionPoolConfiguration.builder(ConnectionFactories.get(options))
            .initialSize(0)
            .maxAcquireTime(Duration.ofSeconds(2))
            .build();
    return new ConnectionPool(configuration);
  }

  @Bean
  DeviceAccountsRepository deviceAccountsRepository(
      ConnectionPool deviceAccountsPool, @Value("${DEVICE_ACCOUNT_LIMIT:5}") int accountLimit) {
    return new DeviceAccountsRepository(deviceAccountsPool, accountLimit);
  }

  @Bean
  DeviceCredentialService deviceCredentialService(
      DeviceAccountsRepository repository, @Value("${DEVICE_CONTEXT_TTL:P90D}") Duration ttl) {
    return new DeviceCredentialService(repository, ttl);
  }
}
