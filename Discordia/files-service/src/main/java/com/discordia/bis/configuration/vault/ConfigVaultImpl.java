package com.discordia.bis.configuration.vault;

import com.discordia.bis.application.model.valueObject.ThumbnailRecipe;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.configuration.deletion.DeletionProperties;
import com.discordia.bis.configuration.exception.InvalidWorkerConfiguration;
import com.discordia.bis.configuration.google.PubSubProperties;
import com.discordia.bis.configuration.validation.ValidationProperties;
import jakarta.annotation.PostConstruct;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Duration;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Único componente que inyecta parámetros operativos; no almacena credenciales. */
@Component("configVault")
@Getter
@Accessors(fluent = true)
public final class ConfigVaultImpl implements ConfigVault {
  @Value("${bis.avatar-url.enabled:false}")
  private boolean avatarUrlEnabled;

  @Value("${bis.avatar-url.audience:}")
  private String avatarUrlAudience;

  @Value("${bis.avatar-url.caller:}")
  private String avatarUrlCaller;

  @Value("${bis.avatar-url.signer:}")
  private String avatarUrlSigner;

  @Value("${bis.message-upload.audience:}")
  private String messageUploadAudience;

  @Value("${bis.message-upload.caller:}")
  private String messageUploadCaller;

  @Value("${bis.message-upload.bucket:message-files}")
  private String messageUploadBucket;

  @Value("${bis.message-upload.cleanup.enabled:false}")
  private boolean messageAttachmentCleanupEnabled;

  @Value("${bis.message-upload.confirmation.enabled:false}")
  private boolean messageUploadConfirmationEnabled;

  @Value("${bis.message-upload.confirmation.subscription:}")
  private String messageUploadSubscription;

  @Value("${bis.message-upload.signer:}")
  private String messageUploadSigner;

  @Value("${bis.message-upload.download.messaging-origin:}")
  private String messageDownloadMessagingOrigin;

  @Value("${bis.message-upload.download.servers-origin:}")
  private String messageDownloadServersOrigin;

  @Value("${bis.message-upload.download.gateway-subject:}")
  private String messageDownloadGatewaySubject;

  @Value("${bis.message-upload.download.enabled:false}")
  private boolean messageDownloadEnabled;

  @Value("${bis.message-upload.enabled:false}")
  private boolean messageUploadEnabled;

  @Value("${bis.thumbnail.recovery.enabled:false}")
  private boolean recoverMissingThumbnailFeatureEnabled;

  @Value("${bis.thumbnail.recovery.interval:15m}")
  private Duration missingThumbnailRecoveryInterval;

  @Value("${bis.thumbnail.recovery.batch-size:100}")
  private int missingThumbnailRecoveryBatchSize;

  @Value("${bis.thumbnail.enabled:false}")
  private boolean thumbnailEnabled;

  @Value("${bis.thumbnail.concurrency:2}")
  private int thumbnailConcurrency;

  @Value("${bis.thumbnail.lease:5m}")
  private Duration thumbnailLease;

  @Value("${bis.thumbnail.poll-interval:1s}")
  private Duration thumbnailPollInterval;

  @Value("${bis.thumbnail.http-timeout:30s}")
  private Duration thumbnailHttpTimeout;

  @Value("${bis.thumbnail.signed-url-ttl:10m}")
  private Duration thumbnailSignedUrlTtl;

  @Value("${bis.thumbnail.endpoint:}")
  private String thumbnailEndpoint;

  @Value("${bis.thumbnail.signer:}")
  private String thumbnailSigner;

  @Value("${bis.thumbnail.max-dimension:256}")
  private int thumbnailMaxDimension;

  @Value("${bis.thumbnail.quality:80}")
  private int thumbnailQuality;

  @Value("${bis.thumbnail.max-bytes:300000}")
  private int thumbnailMaxBytes;

  @Value("${bis.validation.max-dimension:8192}")
  private int validationMaxDimension;

  @Value("${bis.validation.max-pixels:10000000}")
  private long validationMaxPixels;

  @Value("${bis.validation.concurrency:8}")
  private int validationConcurrency;

  @Value("${bis.validation.lease:2m}")
  private Duration validationLease;

  @Value("${bis.validation.pending-bucket:}")
  private String pendingBucket;

  @Value("${bis.validation.validated-bucket:}")
  private String validatedBucket;

  @Value("${bis.validation.outbox-concurrency:2}")
  private int outboxConcurrency;

  @Value("${bis.validation.outbox-lease:2m}")
  private Duration outboxLease;

  @Value("${bis.validation.confirm-timeout:10s}")
  private Duration confirmTimeout;

  @Value("${bis.deletion.concurrency:2}")
  private int deletionConcurrency;

  @Value("${bis.deletion.lease:2m}")
  private Duration deletionLease;

  @Value("${bis.deletion.listener-concurrency:1}")
  private int deletionListenerConcurrency;

  @Value("${bis.google.pubsub.subscription:}")
  private String pubSubSubscription;

  @Value("${bis.google.pubsub.concurrency:8}")
  private int pubSubConcurrency;

  @Value("${bis.google.pubsub.max-outstanding-bytes:40000000}")
  private long pubSubMaxOutstandingBytes;

  @Value("${bis.google.pubsub.max-ack-extension:30m}")
  private Duration pubSubMaxAckExtension;

  @Value("${bis.validation.enabled:false}")
  private boolean validationEnabled;

  @Value("${bis.deletion.enabled:false}")
  private boolean deletionEnabled;

  @Value("${bis.google.pubsub.enabled:false}")
  private boolean pubSubEnabled;

  @Value("${bis.google.storage.enabled:false}")
  private boolean storageEnabled;

  @Value("${bis.tasks.enabled:false}")
  private boolean tasksEnabled;

  @Value("${spring.datasource.hikari.maximum-pool-size:10}")
  private int databasePoolSize;

  @Value("${spring.flyway.enabled:false}")
  private boolean flywayEnabled;

  @Value("${server.port:80}")
  private int serverPort;

  @Value("${logging.structured.ecs.service.environment:local}")
  private String environmentName;

  @PostConstruct
  void validateSettings() {
    if (avatarUrlEnabled
        && (!tasksEnabled
            || !storageEnabled
            || avatarUrlAudience.isBlank()
            || avatarUrlCaller.isBlank()
            || !avatarUrlSigner.endsWith(".iam.gserviceaccount.com")
            || pendingBucket.isBlank()
            || validatedBucket.isBlank())) {
      throw new InvalidWorkerConfiguration();
    }
    if (messageDownloadEnabled
        && (!messageUploadEnabled
            || !tasksEnabled
            || !storageEnabled
            || messageDownloadGatewaySubject.isBlank()
            || messageDownloadGatewaySubject.equals(messageUploadCaller))) {
      throw new InvalidWorkerConfiguration();
    }
    if (recoverMissingThumbnailFeatureEnabled
        && (!thumbnailEnabled
            || thumbnailPollInterval.toMillis() < 1
            || missingThumbnailRecoveryInterval.toSeconds() < 1
            || missingThumbnailRecoveryInterval.getNano() != 0
            || missingThumbnailRecoveryBatchSize < 1
            || missingThumbnailRecoveryBatchSize > 1000)) throw new InvalidWorkerConfiguration();
    if (thumbnailEnabled) {
      new ThumbnailRecipe(thumbnailMaxDimension, thumbnailQuality, thumbnailMaxBytes);
      if (!storageEnabled
          || !tasksEnabled
          || thumbnailConcurrency < 1
          || thumbnailConcurrency > 256
          || thumbnailLease.toMillis() < 1
          || thumbnailHttpTimeout.toMillis() < 1
          || thumbnailSignedUrlTtl.toMillis() < 1
          || thumbnailHttpTimeout.multipliedBy(4).compareTo(thumbnailLease) >= 0
          || thumbnailSignedUrlTtl.compareTo(thumbnailLease) <= 0
          || thumbnailEndpoint == null
          || !thumbnailEndpoint.startsWith("https://ik.imagekit.io/")
          || thumbnailEndpoint.contains("?")
          || thumbnailEndpoint.contains("#")
          || thumbnailSigner == null
          || !thumbnailSigner.endsWith(".iam.gserviceaccount.com"))
        throw new InvalidWorkerConfiguration();
    }
    if ((validationEnabled
            && (validationConcurrency < 1
                || validationMaxDimension < 1
                || validationMaxPixels < 1
                || validationConcurrency > 256
                || validationLease.toMillis() < 1))
        || databasePoolSize < 1
        || serverPort < 0
        || serverPort > 65535
        || deletionListenerConcurrency < 1) {
      throw new InvalidWorkerConfiguration();
    }
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();
      if (validationEnabled || deletionEnabled || thumbnailEnabled) {
        var settings =
            new ValidationProperties(
                pendingBucket, validatedBucket, outboxConcurrency, outboxLease, confirmTimeout);
        if (!validator.validate(settings).isEmpty()) throw new InvalidWorkerConfiguration();
      }
      if (deletionEnabled) new DeletionProperties(deletionConcurrency, deletionLease);
      if (pubSubEnabled) validateSubscription(validator, pubSubSubscription);
      if (messageUploadConfirmationEnabled) {
        if (!tasksEnabled
            || outboxConcurrency < 1
            || outboxConcurrency > 32
            || messageUploadBucket.isBlank()
            || messageUploadSubscription.equals(pubSubSubscription)
            || messageUploadBucket.equals(pendingBucket)
            || messageUploadBucket.equals(validatedBucket)) {
          throw new InvalidWorkerConfiguration();
        }
        ValidationProperties.checkOutboxTiming(outboxLease, confirmTimeout);
        validateSubscription(validator, messageUploadSubscription);
      }
    }
  }

  private void validateSubscription(Validator validator, String subscription) {
    var settings =
        new PubSubProperties(
            subscription, pubSubConcurrency, pubSubMaxOutstandingBytes, pubSubMaxAckExtension);
    if (!validator.validate(settings).isEmpty()) throw new InvalidWorkerConfiguration();
  }
}
