package com.discordia.bis.configuration.vault;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.application.port.out.*;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.io.FileSystemResource;

class VaultConfigurationTest {
  @Test
  void recoveryEnvironmentFlagAndLimitsResolveThroughCatalog() {
    runner
        .withInitializer(
            context -> {
              var yaml = new YamlPropertiesFactoryBean();
              yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
              context
                  .getEnvironment()
                  .getPropertySources()
                  .addLast(new PropertiesPropertySource("yaml", yaml.getObject()));
            })
        .withPropertyValues(
            "BIS_THUMBNAIL_ENABLED=true",
            "BIS_RECOVER_MISSING_THUMBNAIL_FEATURE_ENABLED=true",
            "BIS_MISSING_THUMBNAIL_RECOVERY_INTERVAL=30m",
            "BIS_MISSING_THUMBNAIL_RECOVERY_BATCH_SIZE=10",
            "BIS_STORAGE_ENABLED=true",
            "BIS_TASKS_ENABLED=true",
            "GCS_PENDING_BUCKET=synthetic-pending",
            "GCS_VALIDATED_BUCKET=synthetic-validated",
            "BIS_THUMBNAIL_ENDPOINT=https://ik.imagekit.io/synthetic/bis-tn",
            "BIS_THUMBNAIL_SIGNER=synthetic@synthetic.iam.gserviceaccount.com")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var config = context.getBean(ConfigVault.class);
              assertThat(config.recoverMissingThumbnailFeatureEnabled()).isTrue();
              assertThat(config.missingThumbnailRecoveryInterval())
                  .isEqualTo(Duration.ofMinutes(30));
              assertThat(config.missingThumbnailRecoveryBatchSize()).isEqualTo(10);
            });
  }

  @Test
  void productionCatalogResolvesSyntheticEnvironmentInputsAndSpringAliases() {
    runner
        .withInitializer(
            context -> {
              var yaml = new YamlPropertiesFactoryBean();
              yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
              context
                  .getEnvironment()
                  .getPropertySources()
                  .addLast(new PropertiesPropertySource("production-catalog", yaml.getObject()));
            })
        .withPropertyValues(
            "BIS_VALIDATION_ENABLED=true",
            "BIS_DELETION_ENABLED=false",
            "BIS_PUBSUB_ENABLED=false",
            "GCS_PENDING_BUCKET=synthetic-pending",
            "GCS_VALIDATED_BUCKET=synthetic-validated",
            "BIS_VALIDATION_MAX_DIMENSION=2048",
            "BIS_VALIDATION_MAX_PIXELS=3000000",
            "DB_URL=jdbc:postgresql://test/db",
            "DB_USER=synthetic-user",
            "DB_PASSWORD=synthetic-password",
            "LAVINMQ_URL=amqps://synthetic-user:synthetic-password@test")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var config = context.getBean(ConfigVault.class);
              var secrets = context.getBean(SecretVault.class);
              assertThat(config.validationEnabled()).isTrue();
              assertThat(config.validationMaxDimension()).isEqualTo(2048);
              assertThat(config.validationMaxPixels()).isEqualTo(3_000_000L);
              assertThat(config.pendingBucket()).isEqualTo("synthetic-pending");
              assertThat(secrets.databaseUrl()).isEqualTo("jdbc:postgresql://test/db");
              assertThat(secrets.databasePassword()).isEqualTo("synthetic-password");
              assertThat(secrets.brokerAddress())
                  .isEqualTo(context.getEnvironment().getProperty("spring.rabbitmq.addresses"));
            });
  }

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(
              context ->
                  context
                      .getBeanFactory()
                      .setConversionService(ApplicationConversionService.getSharedInstance()))
          .withUserConfiguration(VaultConfiguration.class);

  @Test
  void vaultComponentsExistWithoutEnablingIntegrationsOrRequiringSecrets() {
    runner.run(
        context -> {
          assertThat(context)
              .hasNotFailed()
              .hasSingleBean(ConfigVault.class)
              .hasSingleBean(SecretVault.class)
              .hasSingleBean(ContractVault.class);
          assertThat(context.getBean(ConfigVault.class).validationEnabled()).isFalse();
          assertThat(context.getBean(ConfigVault.class).validationMaxDimension()).isEqualTo(8192);
          assertThat(context.getBean(ConfigVault.class).validationMaxPixels())
              .isEqualTo(10_000_000L);
          assertThat(context.getBean(SecretVault.class).databasePassword()).isEmpty();
        });
  }

  @Test
  void validationResolvesBucketsAndOperationalSettingsThroughConfig() {
    runner
        .withPropertyValues(
            "bis.validation.enabled=true",
            "bis.validation.pending-bucket=upload-bucket",
            "bis.validation.validated-bucket=approved-bucket",
            "bis.validation.outbox-concurrency=4")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var config = context.getBean(ConfigVault.class);
              assertThat(config.pendingBucket()).isEqualTo("upload-bucket");
              assertThat(config.validatedBucket()).isEqualTo("approved-bucket");
              assertThat(config.outboxConcurrency()).isEqualTo(4);
            });
  }

  @Test
  void deletionResolvesIntervalsAndLeaseWithoutValidation() {
    runner
        .withPropertyValues(
            "bis.deletion.enabled=true",
            "bis.validation.pending-bucket=upload-bucket",
            "bis.validation.validated-bucket=approved-bucket",
            "bis.deletion.lease=3m")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var config = context.getBean(ConfigVault.class);
              assertThat(config.deletionLease()).isEqualTo(Duration.ofMinutes(3));
              assertThat(config.validationEnabled()).isFalse();
            });
  }

  @Test
  void enabledFlowRejectsMissingBucketsOrInvalidPeriodsAndPubSubLimits() {
    runner
        .withPropertyValues("bis.validation.enabled=true")
        .run(context -> assertThat(context).hasFailed());
    runner
        .withPropertyValues(
            "bis.google.pubsub.enabled=true",
            "bis.google.pubsub.subscription=projects/test/subscriptions/bis",
            "bis.google.pubsub.concurrency=0")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void enabledValidationRejectsNonPositiveImageLimits() {
    for (String property :
        new String[] {"bis.validation.max-dimension", "bis.validation.max-pixels"}) {
      for (String value : new String[] {"0", "-1"}) {
        runner
            .withPropertyValues(
                "bis.validation.enabled=true",
                "bis.validation.pending-bucket=upload-bucket",
                "bis.validation.validated-bucket=approved-bucket",
                property + "=" + value)
            .run(context -> assertThat(context).hasFailed());
      }
    }
  }

  @Test
  void secretsAreSeparateAndNeverAppearInToString() {
    runner
        .withPropertyValues(
            "spring.datasource.url=jdbc:postgresql://test/db",
            "spring.datasource.username=synthetic-user",
            "spring.datasource.password=synthetic-password",
            "spring.rabbitmq.addresses=amqps://synthetic-user:synthetic-password@test")
        .run(
            context -> {
              var secrets = context.getBean(SecretVault.class);
              assertThat(secrets.databaseUrl()).isEqualTo("jdbc:postgresql://test/db");
              assertThat(secrets.databaseUsername()).isEqualTo("synthetic-user");
              assertThat(secrets.databasePassword()).isEqualTo("synthetic-password");
              assertThat(secrets.brokerAddress()).startsWith("amqps://");
              assertThat(secrets.toString()).isEqualTo("SecretVault[redacted]");
            });
  }
}
