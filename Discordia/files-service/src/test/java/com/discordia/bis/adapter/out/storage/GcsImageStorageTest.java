package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.support.ImageSamples;
import com.google.cloud.ReadChannel;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.CopyWriter;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

class GcsImageStorageTest {
  private final Logger logger = (Logger) LoggerFactory.getLogger(GcsImageStorage.class);
  private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

  @BeforeEach
  void attachLogs() {
    logs.start();
    logger.addAppender(logs);
  }

  @AfterEach
  void detachLogs() {
    logger.detachAppender(logs);
    logs.stop();
  }

  @Test
  void permissionFailuresIdentifyReadOrCopyWithoutExposingProviderDetails() {
    var denied = new StorageException(403, "private-provider-details-and-object-url");
    when(storage.get(any(BlobId.class), any(Storage.BlobGetOption[].class))).thenThrow(denied);
    when(storage.copy(any(Storage.CopyRequest.class))).thenThrow(denied);
    assertThatThrownBy(() -> adapter.read(upload.source())).isSameAs(denied);
    assertThatThrownBy(
            () ->
                adapter.promote(
                    upload,
                    "validated-bucket",
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", 12)))
        .isSameAs(denied);
    assertThat(logs.list)
        .hasSize(2)
        .allSatisfy(
            entry -> {
              assertThat(entry.getThrowableProxy()).isNull();
              assertThat(entry.getFormattedMessage())
                  .doesNotContain("private-provider", "pending-bucket", "validated-bucket");
              assertThat(entry.getKeyValuePairs())
                  .allSatisfy(
                      pair ->
                          assertThat(String.valueOf(pair.value))
                              .doesNotContain(
                                  "private-provider", "pending-bucket", "validated-bucket"));
              assertThat(entry.getKeyValuePairs())
                  .anySatisfy(
                      pair -> {
                        assertThat(pair.key).isEqualTo("provider_status_code");
                        assertThat(pair.value).isEqualTo(403);
                      });
            });
    assertThat(
            logs.list.stream()
                .flatMap(entry -> entry.getKeyValuePairs().stream())
                .filter(pair -> pair.key.equals("storage_operation"))
                .map(pair -> pair.value))
        .containsExactly("READ", "COPY");
  }

  private final Storage storage = mock(Storage.class);
  private final GcsImageStorage adapter =
      new GcsImageStorage(storage, "pending-bucket", "validated-bucket");
  private final ImageUpload upload =
      new ImageUpload(
          UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a"),
          new ObjectVersion("pending-bucket", "pending/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a", 101));

  @Test
  void destinationGuardRejectsForeignBucketsBeforeCallingGcs() {
    assertThatThrownBy(
            () ->
                adapter.promote(
                    upload,
                    "foreign",
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", 100)))
        .isInstanceOf(com.discordia.bis.adapter.exception.InvalidPromotion.class);
    verifyNoInteractions(storage);
  }

  @Test
  void imageGuardRejectsContentRejectionsBeforeCallingGcs() {
    assertThatThrownBy(
            () ->
                adapter.promote(
                    upload, "validated-bucket", ImageValidation.rejected("INVALID", 100)))
        .isInstanceOf(com.discordia.bis.adapter.exception.InvalidPromotion.class);
    verifyNoInteractions(storage);
  }

  @Test
  void downloadsOnlyAnExactGenerationAndClosesTheChannel() throws Exception {
    byte[] bytes = ImageSamples.image("png");
    Blob source = source(bytes.length);
    ReadChannel channel = mock(ReadChannel.class);
    when(storage.reader(any(BlobId.class), any(Storage.BlobSourceOption[].class)))
        .thenReturn(channel);
    var offset = new AtomicInteger();
    when(channel.read(any(ByteBuffer.class)))
        .thenAnswer(
            invocation -> {
              ByteBuffer buffer = invocation.getArgument(0);
              int n = Math.min(buffer.remaining(), bytes.length - offset.get());
              if (n == 0) {
                return -1;
              }
              buffer.put(bytes, offset.getAndAdd(n), n);
              return n;
            });
    var result = adapter.read(upload.source());
    assertThat(result.size()).isEqualTo(source.getSize());
    byte[] actual = new byte[bytes.length];
    result.bytes().get(actual);
    assertThat(actual).isEqualTo(bytes);
    verify(storage)
        .reader(
            eq(BlobId.of("pending-bucket", upload.source().object(), 101L)),
            eq(Storage.BlobSourceOption.generationMatch(101)));
    verify(channel).close();
  }

  @Test
  void refusesOversizeBeforeDownloadingAndClassifiesIncompleteReadsAsTechnical() throws Exception {
    source(5_000_001);
    assertThat(adapter.read(upload.source()).size()).isEqualTo(5_000_001);
    verify(storage, never()).reader(any(BlobId.class), any(Storage.BlobSourceOption[].class));
    source(12);
    var channel = mock(ReadChannel.class);
    when(storage.reader(any(BlobId.class), any(Storage.BlobSourceOption[].class)))
        .thenReturn(channel);
    when(channel.read(any())).thenReturn(-1);
    assertThatThrownBy(() -> adapter.read(upload.source()))
        .isInstanceOf(IllegalStateException.class);
    when(channel.read(any())).thenReturn(0);
    assertThatThrownBy(() -> adapter.read(upload.source()))
        .isInstanceOf(IllegalStateException.class);
    when(channel.read(any())).thenThrow(new IOException("interrupted read"));
    assertThatThrownBy(() -> adapter.read(upload.source()))
        .isInstanceOf(IllegalStateException.class);
    verify(channel, org.mockito.Mockito.times(3)).close();
  }

  @Test
  void missingGenerationAndForeignBucketAreNotContentRejections() {
    assertThatThrownBy(() -> adapter.read(upload.source()))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(
            () -> adapter.read(new ObjectVersion("foreign", upload.source().object(), 1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void copyUsesExactSourceExclusiveDestinationAndTrustedMetadata() {
    var copied = destination();
    var writer = mock(CopyWriter.class);
    when(storage.copy(any(Storage.CopyRequest.class))).thenReturn(writer);
    when(writer.getResult()).thenReturn(copied);
    var result =
        adapter.promote(
            upload,
            "validated-bucket",
            ImageValidation.approved(UploadKind.AVATAR, "image/png", 100));
    assertThat(result.generation()).isEqualTo(202);
    var request = ArgumentCaptor.forClass(Storage.CopyRequest.class);
    verify(storage).copy(request.capture());
    assertThat(request.getValue().getSource())
        .isEqualTo(BlobId.of("pending-bucket", upload.source().object(), 101L));
    assertThat(request.getValue().getSourceOptions())
        .contains(Storage.BlobSourceOption.generationMatch(101));
    assertThat(request.getValue().getTargetOptions())
        .contains(Storage.BlobTargetOption.doesNotExist());
    assertThat(request.getValue().getTarget().getContentType()).isEqualTo("image/png");
    assertThat(request.getValue().getTarget().getMetadata()).isEqualTo(copied.getMetadata());
  }

  @Test
  void preconditionConflictRecoversOnlyMatchingProvenance() {
    when(storage.copy(any())).thenThrow(new StorageException(412, "destination exists"));
    var blob = destination();
    when(storage.get(eq(BlobId.of("validated-bucket", upload.destinationObject()))))
        .thenReturn(blob);
    assertThat(
            adapter
                .promote(
                    upload,
                    "validated-bucket",
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", 100))
                .generation())
        .isEqualTo(202);
    when(blob.getMetadata()).thenReturn(Map.of("bis-upload-id", UUID.randomUUID().toString()));
    assertThatThrownBy(
            () ->
                adapter.promote(
                    upload,
                    "validated-bucket",
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", 100)))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void doesNotOverwriteOnOtherErrorsOrPromoteRejections() {
    when(storage.copy(any())).thenThrow(new StorageException(503, "unavailable"));
    assertThatThrownBy(
            () ->
                adapter.promote(
                    upload,
                    "validated-bucket",
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", 100)))
        .isInstanceOf(StorageException.class);
    assertThatThrownBy(
            () ->
                adapter.promote(
                    upload,
                    "foreign",
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", 100)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                adapter.promote(
                    upload, "validated-bucket", ImageValidation.rejected("INVALID", 100)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private Blob source(long size) {
    var blob = mock(Blob.class);
    when(blob.getSize()).thenReturn(size);
    when(storage.get(
            eq(BlobId.of("pending-bucket", upload.source().object(), 101L)),
            any(Storage.BlobGetOption[].class)))
        .thenReturn(blob);
    return blob;
  }

  private Blob destination() {
    var blob = mock(Blob.class);
    when(blob.getBucket()).thenReturn("validated-bucket");
    when(blob.getName()).thenReturn(upload.destinationObject());
    when(blob.getGeneration()).thenReturn(202L);
    when(blob.getSize()).thenReturn(100L);
    when(blob.getContentType()).thenReturn("image/png");
    when(blob.getMetadata())
        .thenReturn(
            Map.of(
                "bis-upload-id",
                upload.id().toString(),
                "bis-source-bucket",
                "pending-bucket",
                "bis-source-object",
                upload.source().object(),
                "bis-source-generation",
                "101"));
    return blob;
  }
}
