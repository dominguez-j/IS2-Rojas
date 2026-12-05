package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.support.ThumbnailSamples;
import com.google.cloud.storage.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ThumbnailDeletionStorageTest {
  @Test
  void installsPermanentFenceOverOwnedThumbnailWithGenerationPrecondition() {
    var job = ThumbnailSamples.job();
    var storage = mock(Storage.class);
    var image = mock(Blob.class);
    when(image.getBucket()).thenReturn(job.source().bucket());
    when(image.getName()).thenReturn(job.destinationObject());
    when(image.getGeneration()).thenReturn(303L);
    when(image.getSize()).thenReturn(123L);
    when(image.getMetadata())
        .thenReturn(
            Map.of(
                "bis-upload-id",
                job.uploadId().toString(),
                "bis-source-bucket",
                job.original().bucket(),
                "bis-source-object",
                job.original().object(),
                "bis-source-generation",
                Long.toString(job.original().generation()),
                "bis-object-kind",
                "thumbnail"));
    when(storage.get(BlobId.of(job.source().bucket(), job.destinationObject()))).thenReturn(image);
    when(storage.create(
            any(BlobInfo.class), eq(new byte[0]), any(Storage.BlobTargetOption[].class)))
        .thenAnswer(
            call -> {
              var info = (BlobInfo) call.getArgument(0);
              var fence = mock(Blob.class);
              when(fence.getBucket()).thenReturn(info.getBucket());
              when(fence.getName()).thenReturn(info.getName());
              when(fence.getGeneration()).thenReturn(900L);
              when(fence.getSize()).thenReturn(0L);
              when(fence.getContentType()).thenReturn(info.getContentType());
              when(fence.getMetadata()).thenReturn(info.getMetadata());
              return fence;
            });
    var work =
        new DeletionWork(
            UUID.randomUUID(),
            job.uploadId(),
            UploadKind.AVATAR,
            List.of(
                new ObjectLocation(job.source().bucket(), job.destinationObject()),
                new ObjectLocation(job.original().bucket(), job.original().object())));
    new GcsDeletionStorage(storage).fence(work);
    verify(storage)
        .create(
            any(BlobInfo.class),
            eq(new byte[0]),
            eq(Storage.BlobTargetOption.generationMatch(303)));
    assertThat(
            work.requiresProvenance(
                new ObjectLocation(job.source().bucket(), job.destinationObject())))
        .isTrue();
  }
}
