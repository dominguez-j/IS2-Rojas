package com.discordia.bis.adapter.out.persistence;

import com.discordia.bis.adapter.out.persistence.repository.*;
import com.discordia.bis.adapter.out.persistence.repository.UploadControlJpaRepository;
import com.discordia.bis.adapter.out.scheduled.BrokerTaskAdmitted;
import com.discordia.bis.adapter.out.scheduled.validation.OutboxTaskAdmitted;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.configuration.persistence.JpaPersistenceConfiguration;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.Map;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalApplicationListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Usa JPA real sobre el PostgreSQL descartable; valida las migraciones, sin crear tablas con ORM.
 */
final class JpaPersistenceFixture implements AutoCloseable {
  private final AnnotationConfigApplicationContext context;
  private AnnotationConfigApplicationContext workflows;
  private final boolean validationEnabled;
  private final boolean deletionEnabled;
  private final boolean thumbnailEnabled;
  private final boolean recoveryEnabled;
  private final boolean attachmentCleanupEnabled;

  JpaPersistenceFixture(DataSource source) {
    this(source, true, true);
  }

  JpaPersistenceFixture(DataSource source, boolean validationEnabled, boolean deletionEnabled) {
    this(source, validationEnabled, deletionEnabled, false);
  }

  JpaPersistenceFixture(
      DataSource source,
      boolean validationEnabled,
      boolean deletionEnabled,
      boolean thumbnailEnabled) {
    this(source, validationEnabled, deletionEnabled, thumbnailEnabled, false);
  }

  JpaPersistenceFixture(
      DataSource source,
      boolean validationEnabled,
      boolean deletionEnabled,
      boolean thumbnailEnabled,
      boolean recoveryEnabled) {
    this(source, validationEnabled, deletionEnabled, thumbnailEnabled, recoveryEnabled, false);
  }

  JpaPersistenceFixture(
      DataSource source,
      boolean validationEnabled,
      boolean deletionEnabled,
      boolean thumbnailEnabled,
      boolean recoveryEnabled,
      boolean attachmentCleanupEnabled) {
    this.recoveryEnabled = recoveryEnabled;
    this.attachmentCleanupEnabled = attachmentCleanupEnabled;
    this.thumbnailEnabled = thumbnailEnabled;
    this.validationEnabled = validationEnabled;
    this.deletionEnabled = deletionEnabled;
    context = new AnnotationConfigApplicationContext();
    context
        .getEnvironment()
        .getPropertySources()
        .addFirst(new MapPropertySource("fixture", Map.of("bis.tasks.enabled", "true")));
    context.registerBean(DataSource.class, () -> source);
    context.register(JpaInfrastructure.class, JpaPersistenceConfiguration.class);
    context.refresh();
  }

  PersistenceStore store() {
    return context.getBean(PersistenceStore.class);
  }

  PlatformTransactionManager manager() {
    return context.getBean(PlatformTransactionManager.class);
  }

  TransactionTemplate transaction() {
    return new TransactionTemplate(manager());
  }

  void onOutboxCommit(Consumer<OutboxTaskAdmitted> wake) {
    context.addApplicationListener(TransactionalApplicationListener.forPayload(wake));
  }

  TransactionalApplicationListener<?> onBrokerTaskCommit(Consumer<BrokerTaskAdmitted> wake) {
    var listener = TransactionalApplicationListener.forPayload(wake);
    context.addApplicationListener(listener);
    return listener;
  }

  void removeListener(TransactionalApplicationListener<?> listener) {
    context.removeApplicationListener(listener);
  }

  <T> T bean(Class<T> type) {
    if (workflows == null) {
      workflows = new AnnotationConfigApplicationContext();
      workflows.setParent(context);
      if (attachmentCleanupEnabled) {
        workflows
            .getEnvironment()
            .getPropertySources()
            .addFirst(
                new MapPropertySource(
                    "attachments",
                    Map.of(
                        "bis.message-upload.confirmation.enabled",
                        "true",
                        "bis.message-upload.confirmation.subscription",
                        "projects/synthetic/subscriptions/attachments",
                        "bis.validation.outbox-event-dispatch",
                        "true")));
      }
      workflows
          .getEnvironment()
          .getPropertySources()
          .addFirst(
              new MapPropertySource(
                  "thumbnails",
                  Map.of(
                      "bis.thumbnail.enabled",
                      Boolean.toString(thumbnailEnabled),
                      "bis.thumbnail.recovery.enabled",
                      Boolean.toString(recoveryEnabled),
                      "bis.thumbnail.recovery.batch-size",
                      "2",
                      "bis.google.storage.enabled",
                      Boolean.toString(thumbnailEnabled),
                      "bis.thumbnail.endpoint",
                      "https://ik.imagekit.io/synthetic/bis-tn",
                      "bis.thumbnail.signer",
                      "synthetic@synthetic.iam.gserviceaccount.com")));
      workflows
          .getEnvironment()
          .getPropertySources()
          .addFirst(
              new MapPropertySource(
                  "workflows",
                  Map.of(
                      "bis.tasks.enabled",
                      "true",
                      "bis.message-upload.cleanup.enabled",
                      Boolean.toString(attachmentCleanupEnabled),
                      "bis.message-upload.linked-deletion.enabled",
                      Boolean.toString(attachmentCleanupEnabled),
                      "bis.deletion.enabled",
                      Boolean.toString(deletionEnabled),
                      "bis.validation.enabled",
                      Boolean.toString(validationEnabled),
                      "bis.validation.pending-bucket",
                      "pending-bucket",
                      "bis.validation.validated-bucket",
                      "validated-bucket")));
      workflows.register(WorkflowTestConfiguration.class);
      workflows.refresh();
    }
    return workflows.getBean(type);
  }

  <T> T bean(String name, Class<T> type) {
    bean(TaskRepository.class);
    return workflows.getBean(name, type);
  }

  public void close() {
    if (workflows != null) workflows.close();
    context.close();
  }

  @TestConfiguration(proxyBeanMethods = false)
  @EnableJpaRepositories(basePackageClasses = UploadControlJpaRepository.class)
  static class JpaInfrastructure {
    @Bean
    PersistenceStore persistenceStore(
        EntityManager entityManager,
        UploadControlJpaRepository uploads,
        PromotionJpaRepository promotions,
        DeletionRequestJpaRepository deletions,
        DeletionDeliveryJpaRepository deliveries,
        InboxJpaRepository inbox,
        OutboxJpaRepository outbox,
        WorkerTaskJpaRepository tasks,
        PlatformTransactionManager manager) {
      return new PersistenceStore(
          entityManager,
          uploads,
          promotions,
          deletions,
          deliveries,
          inbox,
          outbox,
          tasks,
          new TransactionTemplate(manager),
          JsonMapper.builder().build());
    }

    @Bean
    LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
      var factory = new LocalContainerEntityManagerFactoryBean();
      factory.setDataSource(source);
      factory.setPackagesToScan("com.discordia.bis.adapter.out.persistence.entity");
      factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
      factory.setJpaPropertyMap(
          Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.jdbc.time_zone", "UTC"));
      return factory;
    }

    @Bean
    PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
      return new JpaTransactionManager(factory);
    }
  }
}
