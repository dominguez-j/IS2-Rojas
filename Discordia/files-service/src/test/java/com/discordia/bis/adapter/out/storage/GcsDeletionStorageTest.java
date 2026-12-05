package com.discordia.bis.adapter.out.storage;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.exception.DeletionProvenanceMismatch;
import com.discordia.bis.adapter.exception.GcsDeletionFailure;
import com.discordia.bis.application.model.valueObject.DeletionWork;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.google.api.gax.paging.Page;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class GcsDeletionStorageTest {
  private final Storage storage = mock(Storage.class);
  private final GcsDeletionStorage adapter = new GcsDeletionStorage(storage);
  private final UUID upload = UUID.randomUUID();
  private final DeletionWork work =
      new DeletionWork(
          UUID.randomUUID(),
          upload,
          UploadKind.AVATAR,
          List.of(
              new com.discordia.bis.application.model.valueObject.ObjectLocation(
                  "validated-bucket", "avatars/" + upload),
              new com.discordia.bis.application.model.valueObject.ObjectLocation(
                  "pending-bucket", "pending/" + upload)));

  @Test
  void absentDestinationAndPendingAreFencedWithCreateOnlyAndEmptyBodies() {
    Blob validated = fence("validated-bucket", work.destinationObject(), 900);
    Blob pending = fence("pending-bucket", pendingKey(), 901);
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class)))
        .thenReturn(validated, pending);
    adapter.fence(work);
    var info = ArgumentCaptor.forClass(BlobInfo.class);
    verify(storage, times(2))
        .create(info.capture(), eq(new byte[0]), eq(Storage.BlobTargetOption.doesNotExist()));
    assertThat(info.getAllValues())
        .extracting(BlobInfo::getName)
        .containsExactly(work.destinationObject(), pendingKey());
  }

  @Test
  void existingImagesAreReplacedConditionallyWithoutAnAbsenceWindow() {
    Blob image = copy(301);
    Blob source = base("pending-bucket", pendingKey(), 101, 123);
    Blob validated = fence("validated-bucket", work.destinationObject(), 900);
    Blob pending = fence("pending-bucket", pendingKey(), 901);
    when(storage.get(BlobId.of("validated-bucket", work.destinationObject()))).thenReturn(image);
    when(storage.get(BlobId.of("pending-bucket", pendingKey()))).thenReturn(source);
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class)))
        .thenReturn(validated, pending);
    adapter.fence(work);
    verify(storage)
        .create(
            any(BlobInfo.class),
            eq(new byte[0]),
            eq(Storage.BlobTargetOption.generationMatch(301)));
    verify(storage)
        .create(
            any(BlobInfo.class),
            eq(new byte[0]),
            eq(Storage.BlobTargetOption.generationMatch(101)));
    verify(storage, never()).delete(any(BlobId.class), any(Storage.BlobSourceOption[].class));
  }

  @Test
  void duplicateRetainsBothFencesAndDeletesOnlyExactOwnedVersions() {
    existingFences();
    pages(
        List.of(copy(301), fence("validated-bucket", work.destinationObject(), 900)),
        List.of(
            base("pending-bucket", pendingKey(), 101, 123),
            fence("pending-bucket", pendingKey(), 901)));
    adapter.fence(work);
    adapter.deleteAuthorizedVersions(work);
    verify(storage, never())
        .create(any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class));
    verify(storage)
        .delete(
            BlobId.of("pending-bucket", pendingKey(), 101L),
            Storage.BlobSourceOption.generationMatch(101));
    verify(storage)
        .delete(
            BlobId.of("validated-bucket", work.destinationObject(), 301L),
            Storage.BlobSourceOption.generationMatch(301));
    verify(storage, never())
        .delete(
            eq(BlobId.of("validated-bucket", work.destinationObject(), 900L)),
            any(Storage.BlobSourceOption[].class));
    verify(storage, never())
        .delete(
            eq(BlobId.of("pending-bucket", pendingKey(), 901L)),
            any(Storage.BlobSourceOption[].class));
  }

  @Test
  void allHistoricalVersionsOfTheSameUploadAreDeletedButMarkersAreKept() {
    existingFences();
    pages(
        List.of(copy(301), copy(302), fence("validated-bucket", work.destinationObject(), 900)),
        List.of(
            base("pending-bucket", pendingKey(), 101, 123),
            base("pending-bucket", pendingKey(), 102, 456),
            fence("pending-bucket", pendingKey(), 901)));
    adapter.deleteAuthorizedVersions(work);
    var identities = ArgumentCaptor.forClass(BlobId.class);
    verify(storage, times(4)).delete(identities.capture(), any(Storage.BlobSourceOption[].class));
    assertThat(identities.getAllValues())
        .extracting(BlobId::getGeneration)
        .containsExactlyInAnyOrder(101L, 102L, 301L, 302L);
  }

  @Test
  void previouslyManagedLocationsRemainRecoverableWithoutCurrentBucketConfiguration() {
    var previousWork =
        new DeletionWork(
            work.deletionId(),
            upload,
            UploadKind.AVATAR,
            List.of(
                new com.discordia.bis.application.model.valueObject.ObjectLocation(
                    "previous-pending", pendingKey()),
                new com.discordia.bis.application.model.valueObject.ObjectLocation(
                    "previous-validated", work.destinationObject())));
    var previousPending = fence("previous-pending", pendingKey(), 1001);
    var previousValidated = fence("previous-validated", work.destinationObject(), 1002);
    when(storage.get(BlobId.of("previous-pending", pendingKey()))).thenReturn(previousPending);
    when(storage.get(BlobId.of("previous-validated", work.destinationObject())))
        .thenReturn(previousValidated);
    Page<Blob> empty = mock(Page.class);
    when(empty.iterateAll()).thenReturn(List.of());
    when(storage.list(anyString(), any(Storage.BlobListOption[].class))).thenReturn(empty);
    adapter.fence(previousWork);
    adapter.deleteAuthorizedVersions(previousWork);
    verify(storage, never()).delete(any(BlobId.class), any(Storage.BlobSourceOption[].class));
  }

  @Test
  void unknownProvenanceDoesNotOverwriteOrDeleteAnything() {
    Blob foreign = copy(301);
    when(foreign.getMetadata()).thenReturn(Map.of("bis-upload-id", UUID.randomUUID().toString()));
    when(storage.get(any(BlobId.class))).thenReturn(foreign);
    assertThatThrownBy(() -> adapter.fence(work)).isInstanceOf(DeletionProvenanceMismatch.class);
    verify(storage, never())
        .create(any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class));
    verify(storage, never()).delete(any(BlobId.class), any(Storage.BlobSourceOption[].class));
  }

  @Test
  void concurrentCopyWinningCreateRaceIsRetryableAndDoesNotConfirm() {
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class)))
        .thenThrow(new StorageException(412, "safe"));
    assertThatThrownBy(() -> adapter.fence(work))
        .isInstanceOfSatisfying(
            GcsDeletionFailure.class,
            failure -> {
              assertThat(failure.getOperation()).isEqualTo("WRITE_FENCE");
              assertThat(failure.getStatusCode()).isEqualTo(412);
            });
  }

  @Test
  void missingSourceIsSuccessButTechnicalFailureIsNot() {
    existingFences();
    pages(List.of(), List.of(base("pending-bucket", pendingKey(), 101, 123)));
    when(storage.delete(any(BlobId.class), any(Storage.BlobSourceOption[].class)))
        .thenThrow(new StorageException(404, "safe"));
    adapter.deleteAuthorizedVersions(work);
    when(storage.delete(any(BlobId.class), any(Storage.BlobSourceOption[].class)))
        .thenThrow(new StorageException(503, "safe"));
    assertThatThrownBy(() -> adapter.deleteAuthorizedVersions(work))
        .isInstanceOfSatisfying(
            GcsDeletionFailure.class,
            failure -> {
              assertThat(failure.getOperation()).isEqualTo("DELETE_VERSION");
              assertThat(failure.getStatusCode()).isEqualTo(503);
            });
  }

  @Test
  void disappearanceOrReplacementOfEitherFencePreventsCompletion() {
    existingFences();
    when(storage.get(BlobId.of("pending-bucket", pendingKey()))).thenReturn(null);
    assertThatThrownBy(() -> adapter.deleteAuthorizedVersions(work))
        .isInstanceOf(DeletionProvenanceMismatch.class);
    verify(storage, never()).delete(any(BlobId.class), any(Storage.BlobSourceOption[].class));
  }

  @Test
  void neighbouringKeysAndANewUploadAreNeverTouched() {
    existingFences();
    Blob neighbour =
        base(
            "validated-bucket",
            new StringBuilder(work.destinationObject()).append("-other").toString(),
            600,
            123);
    pages(List.of(neighbour), List.of());
    adapter.deleteAuthorizedVersions(work);
    verify(storage, never()).delete(any(BlobId.class), any(Storage.BlobSourceOption[].class));
  }

  @Test
  void copyAlreadyInFlightCannotReturnAnApprovalAfterBothFencesAreInstalled() throws Exception {
    var liveDestination = new java.util.concurrent.atomic.AtomicReference<Blob>();
    var livePending = new java.util.concurrent.atomic.AtomicReference<Blob>();
    Blob validated = fence("validated-bucket", work.destinationObject(), 900);
    Blob pending = fence("pending-bucket", pendingKey(), 901);
    when(storage.get(BlobId.of("validated-bucket", work.destinationObject())))
        .thenAnswer(invocation -> liveDestination.get());
    when(storage.get(BlobId.of("pending-bucket", pendingKey())))
        .thenAnswer(invocation -> livePending.get());
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class)))
        .thenAnswer(
            invocation -> {
              BlobInfo info = invocation.getArgument(0);
              var live =
                  info.getBucket().equals("validated-bucket") ? liveDestination : livePending;
              Blob marker = info.getBucket().equals("validated-bucket") ? validated : pending;
              if (!live.compareAndSet(null, marker)) throw new StorageException(412, "safe");
              return marker;
            });
    var entered = new java.util.concurrent.CountDownLatch(1);
    var release = new java.util.concurrent.CountDownLatch(1);
    var writer = mock(com.google.cloud.storage.CopyWriter.class);
    when(storage.copy(any(Storage.CopyRequest.class))).thenReturn(writer);
    when(writer.getResult())
        .thenAnswer(
            invocation -> {
              entered.countDown();
              if (!release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                throw new IllegalStateException("safe-timeout");
              if (liveDestination.get() != null) throw new StorageException(412, "safe");
              throw new AssertionError("The deletion fence must remain installed");
            });
    try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
      var late =
          executor.submit(
              () ->
                  new GcsImageStorage(storage, "pending-bucket", "validated-bucket")
                      .promote(
                          new com.discordia.bis.domain.model.ImageUpload(
                              upload,
                              new ObjectVersion("pending-bucket", "pending/" + upload, 101)),
                          "validated-bucket",
                          com.discordia.bis.domain.model.ImageValidation.approved(
                              UploadKind.AVATAR, "image/png", 123)));
      try {
        assertThat(entered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        adapter.fence(work);
        release.countDown();
        assertThatThrownBy(() -> late.get(5, java.util.concurrent.TimeUnit.SECONDS))
            .hasCauseInstanceOf(
                com.discordia.bis.adapter.exception.DestinationProvenanceMismatch.class);
        assertThat(liveDestination.get()).isSameAs(validated);
        assertThat(livePending.get()).isSameAs(pending);
      } finally {
        release.countDown();
      }
    }
  }

  @Test
  void equivalentMarkerReplacementsAreAcceptedInEveryLocationRegardlessOfGeneration() {
    Blob originalDestination = fence("validated-bucket", work.destinationObject(), 900);
    Blob replacementDestination = fence("validated-bucket", work.destinationObject(), 950);
    Blob originalPending = fence("pending-bucket", pendingKey(), 901);
    Blob replacementPending = fence("pending-bucket", pendingKey(), 951);
    when(storage.get(BlobId.of("validated-bucket", work.destinationObject())))
        .thenReturn(originalDestination, replacementDestination);
    when(storage.get(BlobId.of("pending-bucket", pendingKey())))
        .thenReturn(originalPending, replacementPending);
    pages(
        List.of(copy(301), originalDestination, replacementDestination),
        List.of(
            base("pending-bucket", pendingKey(), 101, 123), originalPending, replacementPending));

    adapter.fence(work);
    adapter.deleteAuthorizedVersions(work);

    var deletedVersions = ArgumentCaptor.forClass(BlobId.class);
    verify(storage, times(2))
        .delete(deletedVersions.capture(), any(Storage.BlobSourceOption[].class));
    assertThat(deletedVersions.getAllValues())
        .extracting(BlobId::getGeneration)
        .containsExactlyInAnyOrder(101L, 301L);
  }

  @Test
  void markerOfAnotherUploadIsRejectedEvenWithoutAFixedMarkerGeneration() {
    existingFences();
    Blob foreignMarker = fence("pending-bucket", pendingKey(), 951);
    when(foreignMarker.getMetadata())
        .thenReturn(
            Map.of(
                "bis-object-kind", "deletion-fence",
                "bis-upload-id", UUID.randomUUID().toString(),
                "bis-deletion-id", work.deletionId().toString()));
    when(storage.get(BlobId.of("pending-bucket", pendingKey()))).thenReturn(foreignMarker);

    assertThatThrownBy(() -> adapter.deleteAuthorizedVersions(work))
        .isInstanceOf(DeletionProvenanceMismatch.class);
    verify(storage, never()).list(anyString(), any(Storage.BlobListOption[].class));
    verify(storage, never()).delete(any(BlobId.class), any(Storage.BlobSourceOption[].class));
  }

  @Test
  void concurrentReplacementStillFailsImageGenerationPreconditionWhenInstallingMarker() {
    Blob image = copy(301);
    when(storage.get(BlobId.of("validated-bucket", work.destinationObject()))).thenReturn(image);
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class)))
        .thenThrow(new StorageException(412, "safe"));

    assertThatThrownBy(() -> adapter.fence(work)).isInstanceOf(GcsDeletionFailure.class);
    verify(storage)
        .create(
            any(BlobInfo.class),
            eq(new byte[0]),
            eq(Storage.BlobTargetOption.generationMatch(301)));
    verify(storage, never()).delete(any(BlobId.class), any(Storage.BlobSourceOption[].class));
  }

  private void existingFences() {
    Blob validated = fence("validated-bucket", work.destinationObject(), 900);
    Blob pending = fence("pending-bucket", pendingKey(), 901);
    when(storage.get(BlobId.of("validated-bucket", work.destinationObject())))
        .thenReturn(validated);
    when(storage.get(BlobId.of("pending-bucket", pendingKey()))).thenReturn(pending);
  }

  private void pages(List<Blob> validated, List<Blob> pending) {
    Page<Blob> targets = mock(Page.class);
    Page<Blob> sources = mock(Page.class);
    when(targets.iterateAll()).thenReturn(validated);
    when(sources.iterateAll()).thenReturn(pending);
    when(storage.list(eq("validated-bucket"), any(Storage.BlobListOption[].class)))
        .thenReturn(targets);
    when(storage.list(eq("pending-bucket"), any(Storage.BlobListOption[].class)))
        .thenReturn(sources);
  }

  private Blob copy(long generation) {
    var blob = base("validated-bucket", work.destinationObject(), generation, 123);
    when(blob.getMetadata())
        .thenReturn(
            Map.of(
                "bis-upload-id",
                upload.toString(),
                "bis-source-bucket",
                "pending-bucket",
                "bis-source-object",
                pendingKey(),
                "bis-source-generation",
                "101"));
    return blob;
  }

  private Blob fence(String bucket, String key, long generation) {
    var blob = base(bucket, key, generation, 0);
    when(blob.getContentType()).thenReturn(GcsDeletionStorage.FENCE_TYPE);
    when(blob.getMetadata())
        .thenReturn(
            Map.of(
                "bis-object-kind",
                "deletion-fence",
                "bis-upload-id",
                upload.toString(),
                "bis-deletion-id",
                work.deletionId().toString()));
    return blob;
  }

  private Blob base(String bucket, String key, long generation, long size) {
    var blob = mock(Blob.class);
    when(blob.getBucket()).thenReturn(bucket);
    when(blob.getName()).thenReturn(key);
    when(blob.getGeneration()).thenReturn(generation);
    when(blob.getSize()).thenReturn(size);
    return blob;
  }

  private String pendingKey() {
    return new ObjectVersion("pending-bucket", "pending/" + upload, 101).object();
  }
}
