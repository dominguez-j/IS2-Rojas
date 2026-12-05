package com.discordia.bis.configuration.task;

import com.discordia.bis.adapter.out.scheduled.BoundedTaskExecutor;
import com.discordia.bis.adapter.out.scheduled.FixedDelayScheduler;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.configuration.vault.VaultConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
@Import({VaultConfiguration.class, FixedDelayScheduler.class})
public class SchedulingConfiguration {
  @Bean(destroyMethod = "close")
  @ConditionalOnProperty(name = "bis.thumbnail.recovery.enabled", havingValue = "true")
  BoundedTaskExecutor thumbnailRecoveryTaskExecutor() {
    return new BoundedTaskExecutor("thumbnail-recovery", 1);
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
  BoundedTaskExecutor thumbnailTaskExecutor(ConfigVault config) {
    return new BoundedTaskExecutor("thumbnail", config.thumbnailConcurrency());
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
  BoundedTaskExecutor validationTaskExecutor(ConfigVault config) {
    return new BoundedTaskExecutor("validation", config.validationConcurrency(), false);
  }

  @Bean(destroyMethod = "close")
  BoundedTaskExecutor outboxTaskExecutor(ConfigVault config) {
    return new BoundedTaskExecutor("outbox", config.outboxConcurrency());
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
  BoundedTaskExecutor deletionTaskExecutor(ConfigVault config) {
    return new BoundedTaskExecutor("deletion", config.deletionConcurrency());
  }
}
