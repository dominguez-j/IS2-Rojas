package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.exception.DestinationProvenanceMismatch;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.support.ThumbnailSamples;
import com.google.cloud.storage.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class GcsThumbnailStorageTest {
  Storage storage = mock(Storage.class);
  GcsThumbnailStorage adapter = new GcsThumbnailStorage(storage);
  ThumbnailJob job = ThumbnailSamples.job();

  @Test
  void exclusiveCreationIncludesProvenanceAndRecoversExactGenerationAfter412() {
    final Map<String, String>[] metadata = new Map[1];
    Blob created = mock(Blob.class);
    when(created.getBucket()).thenReturn(job.source().bucket());
    when(created.getName()).thenReturn(job.destinationObject());
    when(created.getGeneration()).thenReturn(303L);
    when(created.getContentType()).thenReturn(ContractVault.THUMBNAIL_CONTENT_TYPE);
    when(created.getSize()).thenReturn((long) ThumbnailSamples.content().bytes().length);
    when(created.getMetadata()).thenAnswer(call -> metadata[0]);
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), eq(Storage.BlobTargetOption.doesNotExist())))
        .thenAnswer(
            call -> {
              metadata[0] = ((BlobInfo) call.getArgument(0)).getMetadata();
              return created;
            });
    assertThat(adapter.write(job, ThumbnailSamples.content()).version().generation())
        .isEqualTo(303);
    assertThat(metadata[0])
        .containsEntry("bis-upload-id", job.uploadId().toString())
        .containsEntry("bis-thumbnail-source-generation", "202")
        .containsEntry("bis-source-generation", "101");
    when(storage.get(BlobId.of(job.source().bucket(), job.destinationObject())))
        .thenReturn(created);
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), eq(Storage.BlobTargetOption.doesNotExist())))
        .thenThrow(new StorageException(412, "synthetic"));
    assertThat(adapter.write(job, ThumbnailSamples.content()).version().generation())
        .isEqualTo(303);
    metadata[0] = new HashMap<>(metadata[0]);
    metadata[0].put("bis-thumbnail-source-generation", "999");
    assertThatThrownBy(() -> adapter.find(job)).isInstanceOf(DestinationProvenanceMismatch.class);
  }

  @Test
  void doesNotOverwriteOrAcceptPermanentFence() {
    Blob fence = mock(Blob.class);
    when(fence.getGeneration()).thenReturn(999L);
    when(fence.getSize()).thenReturn(0L);
    when(storage.get(any(BlobId.class))).thenReturn(fence);
    assertThatThrownBy(() -> adapter.find(job)).isInstanceOf(DestinationProvenanceMismatch.class);
    verify(storage, never())
        .create(any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class));
  }

  @Test
  void missingDestinationIsRecoverableButUnexpectedStorageFailureIsNotSwallowed() {
    assertThat(adapter.find(job)).isEmpty();
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class)))
        .thenThrow(new StorageException(503, "synthetic"));
    assertThatThrownBy(() -> adapter.write(job, ThumbnailSamples.content()))
        .isInstanceOf(StorageException.class);
  }
}
