package com.discordia.bis.adapter.out.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.bis.adapter.exception.GcsDeletionFailure;
import com.discordia.bis.adapter.out.storage.GcsDeletionStorage;
import com.discordia.bis.application.model.valueObject.DeletionWork;
import com.discordia.bis.application.model.valueObject.ObjectLocation;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class Slf4jWorkflowLogTest {
  private final Logger logger = (Logger) LoggerFactory.getLogger(Slf4jWorkflowLog.class);
  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
  private final Slf4jWorkflowLog log = new Slf4jWorkflowLog();
  private final TransactionTemplate transaction = new TransactionTemplate(new TestTransactions());
  private final UUID upload = UUID.randomUUID();
  private final ValidateImage validation =
      new ValidateImage(
          new ImageUpload(
              upload,
              new ObjectVersion(
                  "pending-bucket", new StringBuilder("pending/").append(upload).toString(), 1)),
          Instant.now(),
          "google-1");

  @BeforeEach
  void attach() {
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void detach() {
    logger.detachAppender(appender);
    appender.stop();
  }

  @Test
  void reportsCommittedChangesAndNeverReportsRolledBackSuccess() {
    transaction.executeWithoutResult(
        status -> {
          log.validationCompleted(
              validation, ImageValidation.approved(UploadKind.AVATAR, "image/png", 12));
          assertThat(appender.list).isEmpty();
        });
    assertThat(appender.list).hasSize(1);
    assertThat(appender.list.getFirst().getKeyValuePairs())
        .anySatisfy(
            pair -> {
              assertThat(pair.key).isEqualTo("upload_id");
              assertThat(pair.value).isEqualTo(upload);
            });
    transaction.executeWithoutResult(
        status -> {
          log.validationCompleted(validation, ImageValidation.rejected("INVALID_IMAGE_FORMAT", 12));
          status.setRollbackOnly();
        });
    assertThat(appender.list).hasSize(1);
  }

  @Test
  void recordsPreparationAndCopyProgressWithoutClaimingFinalApproval() {
    var promotion = UUID.randomUUID();
    log.validationStarted(validation);
    log.promotionStarted(validation, promotion);
    transaction.executeWithoutResult(
        status -> {
          log.promotionRecorded(validation, promotion);
          assertThat(appender.list).hasSize(2);
        });
    assertThat(appender.list).hasSize(3);
    assertThat(
            appender.list.stream()
                .flatMap(entry -> entry.getKeyValuePairs().stream())
                .filter(pair -> pair.key.equals("event.action"))
                .map(pair -> pair.value))
        .containsExactly(
            "image.validation.started", "image.promotion.started", "image.promotion.recorded");
    transaction.executeWithoutResult(
        status -> {
          log.promotionRecorded(validation, promotion);
          status.setRollbackOnly();
        });
    assertThat(appender.list).hasSize(3);
  }

  @Test
  void recordsStorageOperationAndStatusOnTheCorrelatedDeletionFailure() {
    var claim =
        new TaskClaim(UUID.randomUUID(), TaskKind.DELETE, "{}", UUID.randomUUID(), Instant.now());
    log.deletionFailed(claim, new GcsDeletionFailure("LIST_VERSIONS", 403), true);
    log.deletionFailed(claim, new IllegalStateException("sensitive-detail"), false);

    assertThat(appender.list).hasSize(2);
    var providerFailure = appender.list.getFirst();
    assertThat(providerFailure.getKeyValuePairs())
        .anyMatch(pair -> pair.key.equals("task_id") && pair.value.equals(claim.taskId()))
        .anyMatch(
            pair -> pair.key.equals("storage_operation") && pair.value.equals("LIST_VERSIONS"))
        .anyMatch(pair -> pair.key.equals("provider_status_code") && pair.value.equals(403));
    assertThat(providerFailure.getThrowableProxy()).isNull();
    var applicationFailure = appender.list.getLast();
    assertThat(applicationFailure.getKeyValuePairs())
        .noneMatch(
            pair ->
                pair.key.equals("storage_operation") || pair.key.equals("provider_status_code"));
    assertThat(applicationFailure.getFormattedMessage()).doesNotContain("sensitive-detail");
    assertThat(applicationFailure.getThrowableProxy()).isNull();
  }

  @Test
  void correlatesInvalidGcsReadAndExplainsRetryWithoutLeakingProviderDetails() {
    var storage = mock(Storage.class);
    var cause =
        new StorageException(400, "Invalid bucket name: private-value\nsecret", "invalid", null);
    when(storage.get(any(BlobId.class))).thenThrow(cause);
    var work =
        new DeletionWork(
            UUID.randomUUID(),
            upload,
            UploadKind.AVATAR,
            List.of(new ObjectLocation("gs://private-value", "pending/" + upload)));
    var failure =
        catchThrowableOfType(
            () -> new GcsDeletionStorage(storage).fence(work), GcsDeletionFailure.class);
    var claim =
        new TaskClaim(UUID.randomUUID(), TaskKind.DELETE, "{}", UUID.randomUUID(), Instant.now());
    log.deletionFailed(claim, failure, false);
    log.deletionFailed(claim, failure, true);
    var first = appender.list.getFirst();
    Map<String, Object> fields =
        first.getKeyValuePairs().stream()
            .collect(Collectors.toMap(pair -> pair.key, pair -> pair.value));
    assertThat(fields)
        .containsEntry("upload_id", upload)
        .containsEntry("deletion_id", work.deletionId())
        .containsEntry("task_id", claim.taskId())
        .containsEntry("storage_operation", "READ_BEFORE_FENCE")
        .containsEntry("storage_bucket_format", "URI_INSTEAD_OF_NAME")
        .containsEntry("storage_object_kind", "PENDING")
        .containsEntry("provider_reason", "invalid")
        .containsEntry("provider_status_code", 400)
        .containsEntry("retry_scheduled", true);
    assertThat(fields.get("error.description").toString()).contains("invalid bucket name");
    assertThat(first.getLevel()).isEqualTo(Level.WARN);
    assertThat(appender.list.getLast().getLevel()).isEqualTo(Level.ERROR);
    assertThat(appender.list.getLast().getKeyValuePairs())
        .anyMatch(pair -> pair.key.equals("retry_scheduled") && pair.value.equals(false));
    assertThat(appender.list)
        .allSatisfy(
            event -> {
              assertThat(event.getKeyValuePairs().toString())
                  .doesNotContain("private-value", "secret", "gs://");
              assertThat(event.getThrowableProxy()).isNull();
            });
    assertThat(failure.getCause()).isSameAs(cause);
  }

  @Test
  void keepsCorrelationExplicitAndDoesNotPrintExternalExceptionDetails() {
    var claim =
        new TaskClaim(
            UUID.randomUUID(), TaskKind.PUBLISH_OUTBOX, "{}", UUID.randomUUID(), Instant.now());
    var event =
        new PendingEvent(
            UUID.randomUUID(),
            "AvatarValidationCompleted.v1",
            "avatar.events",
            "avatar.validated.v1",
            "{}");
    log.publicationConfirmed(event, claim);
    log.publicationFailed(claim, new IllegalStateException("sensitive-provider-detail"), false);
    log.validationFailed(validation, new IllegalStateException("sensitive-provider-detail"), true);
    log.validationCompleted(validation, ImageValidation.rejected("INVALID_IMAGE_FORMAT", 12));
    assertThat(appender.list)
        .hasSize(4)
        .allSatisfy(
            entry -> {
              assertThat(entry.getFormattedMessage()).doesNotContain("sensitive-provider-detail");
              assertThat(entry.getThrowableProxy()).isNull();
              assertThat(entry.getKeyValuePairs())
                  .noneMatch(pair -> pair.key.equals("trace.id") || pair.key.equals("span.id"));
              assertThat(entry.getMDCPropertyMap()).isEmpty();
            });
  }

  private static final class TestTransactions extends AbstractPlatformTransactionManager {
    @Override
    protected Object doGetTransaction() {
      return new Object();
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {}

    @Override
    protected void doCommit(DefaultTransactionStatus status) {}

    @Override
    protected void doRollback(DefaultTransactionStatus status) {}
  }
}
