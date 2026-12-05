package com.discordia.bis.adapter.out.persistence;

import static org.mockito.Mockito.mock;

import com.discordia.bis.adapter.out.image.StructuralImageInspector;
import com.discordia.bis.adapter.out.messaging.RabbitEventPublisher;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.configuration.vault.VaultConfiguration;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.convert.ConversionService;
import tools.jackson.databind.json.JsonMapper;

/** Componentes reales de aplicación/persistencia, con GCS y broker simulados y sin schedulers. */
@TestConfiguration(proxyBeanMethods = false)
@Import(VaultConfiguration.class)
@ComponentScan(
    excludeFilters =
        @ComponentScan.Filter(
            type = FilterType.ASSIGNABLE_TYPE,
            classes = RabbitEventPublisher.class),
    basePackages = {
      "com.discordia.bis.application",
      "com.discordia.bis.adapter.out.persistence.repository",
      "com.discordia.bis.adapter.out.persistence.mapper",
      "com.discordia.bis.adapter.shared",
      "com.discordia.bis.adapter.out.messaging"
    })
class WorkflowTestConfiguration {
  @Bean
  TaskExecutor thumbnailRecoveryTaskExecutor() {
    return mock(TaskExecutor.class);
  }

  @Bean
  ThumbnailStorage thumbnailStorage() {
    return mock(ThumbnailStorage.class);
  }

  @Bean
  ThumbnailTransformer thumbnailTransformer() {
    return mock(ThumbnailTransformer.class);
  }

  @Bean
  TaskExecutor thumbnailTaskExecutor() {
    return mock(TaskExecutor.class);
  }

  @Bean
  PeriodicScheduler periodicScheduler() {
    return mock(PeriodicScheduler.class);
  }

  @Bean
  TaskExecutor outboxTaskExecutor() {
    return mock(TaskExecutor.class);
  }

  @Bean
  TaskExecutor validationTaskExecutor() {
    return mock(TaskExecutor.class);
  }

  @Bean
  TaskExecutor deletionTaskExecutor() {
    return mock(TaskExecutor.class);
  }

  @Bean
  static ConversionService conversionService() {
    return ApplicationConversionService.getSharedInstance();
  }

  @Bean
  JsonMapper jsonMapper() {
    return JsonMapper.builder().build();
  }

  @Bean
  DeletionStorage deletionStorage() {
    return mock(DeletionStorage.class);
  }

  @Bean
  WorkflowLog workflowLog() {
    return mock(WorkflowLog.class);
  }

  @Bean
  EventPublisher eventPublisher() {
    return mock(EventPublisher.class);
  }

  @Bean
  AttachmentCleanupSignalPublisher attachmentCleanupSignalPublisher() {
    return mock(AttachmentCleanupSignalPublisher.class);
  }

  @Bean
  AttachmentCleanupStorage attachmentCleanupStorage() {
    return mock(AttachmentCleanupStorage.class);
  }

  @Bean
  AttachmentCleanupDispatch attachmentCleanupDispatch() {
    return mock(AttachmentCleanupDispatch.class);
  }

  @Bean
  ImageStorage imageStorage() {
    return mock(ImageStorage.class);
  }

  @Bean
  ImageInspector imageInspector(ConfigVault config) {
    return new StructuralImageInspector(config);
  }
}
