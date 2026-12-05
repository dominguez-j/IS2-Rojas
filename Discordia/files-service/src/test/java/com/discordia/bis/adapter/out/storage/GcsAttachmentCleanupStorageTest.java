package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.bis.adapter.exception.DeletionProvenanceMismatch;
import com.discordia.bis.application.port.out.AttachmentCleanupStorage.LiveObject;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GcsAttachmentCleanupStorageTest {
  private static final UUID UPLOAD = UUID.fromString("d5b17bed-3614-4a05-a87e-0ba05959eaea");
  private static final String BUCKET = "message-files";
  private static final String KEY = "dm-files/" + UPLOAD;

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void writesAnEmptyOwnedMarkerUnderTheObservedGeneration(boolean replace) {
    var client = mock(Storage.class);
    var guard =
        replace
            ? Storage.BlobTargetOption.generationMatch(91)
            : Storage.BlobTargetOption.doesNotExist();
    var marker = marker(UPLOAD);
    when(client.create(any(BlobInfo.class), any(byte[].class), eq(guard))).thenReturn(marker);
    var storage = new GcsAttachmentCleanupStorage(client);

    assertThat(
            storage.installFence(
                BUCKET, KEY, UPLOAD, replace ? OptionalLong.of(91) : OptionalLong.empty()))
        .isEqualTo(92);
    verify(client)
        .create(
            BlobInfo.newBuilder(BUCKET, KEY)
                .setContentType(ContractVault.DELETION_MARKER_CONTENT_TYPE)
                .setMetadata(
                    Map.of("bis-upload-id", UPLOAD.toString(), "bis-kind", "message-attachment"))
                .build(),
            new byte[0],
            guard);
    when(client.get(BlobId.of(BUCKET, KEY))).thenReturn(marker);
    assertThat(storage.observe(BUCKET, KEY, UPLOAD)).contains(new LiveObject(92, true));
  }

  @Test
  void refusesToTreatAnotherUploadsMarkerAsAnObjectItCanReplace() {
    var client = mock(Storage.class);
    var foreign = marker(UUID.randomUUID());
    when(client.get(BlobId.of(BUCKET, KEY))).thenReturn(foreign);

    assertThatThrownBy(() -> new GcsAttachmentCleanupStorage(client).observe(BUCKET, KEY, UPLOAD))
        .isInstanceOf(DeletionProvenanceMismatch.class);
  }

  private static Blob marker(UUID owner) {
    var blob = mock(Blob.class);
    when(blob.getBucket()).thenReturn(BUCKET);
    when(blob.getName()).thenReturn(KEY);
    when(blob.getGeneration()).thenReturn(92L);
    when(blob.getSize()).thenReturn(0L);
    when(blob.getContentType()).thenReturn(ContractVault.DELETION_MARKER_CONTENT_TYPE);
    when(blob.getMetadata())
        .thenReturn(Map.of("bis-upload-id", owner.toString(), "bis-kind", "message-attachment"));
    return blob;
  }

  @Test
  void deletesWithBothTheExactVersionAndGenerationPreconditionAndAccepts404() {
    var storage = mock(Storage.class);
    var target = BlobId.of("message-files", "dm-files/test", 91L);
    var guard = Storage.BlobSourceOption.generationMatch(91);
    when(storage.delete(target, guard)).thenThrow(new StorageException(404, "gone"));
    new GcsAttachmentCleanupStorage(storage)
        .delete(new ObjectVersion("message-files", "dm-files/test", 91));
    verify(storage).delete(target, guard);
  }
}
