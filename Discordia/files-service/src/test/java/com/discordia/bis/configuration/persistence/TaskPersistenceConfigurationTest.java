package com.discordia.bis.configuration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.discordia.bis.adapter.out.persistence.mapper.TaskAdmissionEventFactoryImpl;
import com.discordia.bis.adapter.out.persistence.mapper.WorkerTaskEntityMapper;
import com.discordia.bis.adapter.out.persistence.repository.AttachmentCleanupDispatchJpaRepository;
import com.discordia.bis.adapter.out.persistence.repository.AttachmentCleanupGenerationJpaRepository;
import com.discordia.bis.adapter.out.persistence.repository.AttachmentCleanupRecoveryJpaRepository;
import com.discordia.bis.adapter.out.persistence.repository.AttachmentCleanupRepositoryAdapter;
import com.discordia.bis.adapter.out.persistence.repository.LinkedAttachmentDeletionJpaRepository;
import com.discordia.bis.adapter.out.persistence.repository.LinkedAttachmentDeletionRepositoryAdapter;
import com.discordia.bis.adapter.out.persistence.repository.TaskRepositoryAdapter;
import com.discordia.bis.adapter.out.persistence.repository.WorkerDispatchRecoveryJpaRepository;
import com.discordia.bis.adapter.out.persistence.repository.WorkerTaskJpaRepository;
import com.discordia.bis.adapter.shared.JsonUtilities;
import com.discordia.bis.adapter.shared.ObjectUtilities;
import com.discordia.bis.application.model.factory.taskClaim.TaskClaimFactory;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.port.out.TransactionManager;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.dao.annotation.PersistenceExceptionTranslationPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;

class TaskPersistenceConfigurationTest {
  @Test
  void attachmentRepositoriesSupportClassBasedExceptionTranslation() {
    new ApplicationContextRunner()
        .withUserConfiguration(
            AttachmentCleanupRepositoryAdapter.class,
            LinkedAttachmentDeletionRepositoryAdapter.class)
        .withPropertyValues(
            "bis.tasks.enabled=true", "bis.message-upload.linked-deletion.enabled=true")
        .withBean(
            PersistenceExceptionTranslationPostProcessor.class,
            () -> {
              var processor = new PersistenceExceptionTranslationPostProcessor();
              processor.setProxyTargetClass(true);
              return processor;
            })
        .withBean(
            AttachmentCleanupDispatchJpaRepository.class,
            () -> mock(AttachmentCleanupDispatchJpaRepository.class))
        .withBean(
            AttachmentCleanupGenerationJpaRepository.class,
            () -> mock(AttachmentCleanupGenerationJpaRepository.class))
        .withBean(
            AttachmentCleanupRecoveryJpaRepository.class,
            () -> mock(AttachmentCleanupRecoveryJpaRepository.class))
        .withBean(
            LinkedAttachmentDeletionJpaRepository.class,
            () -> mock(LinkedAttachmentDeletionJpaRepository.class))
        .withBean(ConfigVault.class, () -> mock(ConfigVault.class))
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(
                      AopUtils.isCglibProxy(
                          context.getBean(AttachmentCleanupRepositoryAdapter.class)))
                  .isTrue();
              assertThat(
                      AopUtils.isCglibProxy(
                          context.getBean(LinkedAttachmentDeletionRepositoryAdapter.class)))
                  .isTrue();
            });
  }

  @Test
  void persistenceIsOptInAndDoesNotCreateOrMigrateTables() {
    var runner =
        new ApplicationContextRunner()
            .withUserConfiguration(TaskRepositoryAdapter.class, TaskAdmissionEventFactoryImpl.class)
            .withBean(TaskClaimFactory.class, () -> mock(TaskClaimFactory.class))
            .withBean(WorkerTaskEntityMapper.class, () -> mock(WorkerTaskEntityMapper.class))
            .withBean(WorkerTaskJpaRepository.class, () -> mock(WorkerTaskJpaRepository.class))
            .withBean(
                WorkerDispatchRecoveryJpaRepository.class,
                () -> mock(WorkerDispatchRecoveryJpaRepository.class))
            .withBean(TimeProvider.class, () -> mock(TimeProvider.class))
            .withBean(TransactionManager.class, () -> mock(TransactionManager.class))
            .withBean(JsonUtilities.class, () -> mock(JsonUtilities.class))
            .withBean(ObjectUtilities.class, () -> mock(ObjectUtilities.class))
            .withBean(
                PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class));
    runner.run(context -> assertThat(context).doesNotHaveBean(TaskRepository.class));
    runner
        .withPropertyValues("bis.tasks.enabled=true")
        .run(context -> assertThat(context).hasSingleBean(TaskRepository.class));
  }
}
