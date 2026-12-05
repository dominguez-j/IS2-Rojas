package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.adapter.exception.DeletionProvenanceMismatch;
import com.discordia.bis.application.port.out.AttachmentCleanupStorage;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class GcsAttachmentCleanupStorage implements AttachmentCleanupStorage {
  private final Storage storage;

  @Override
  public Optional<LiveObject> observe(String bucket, String objectKey, UUID uploadId) {
    try {
      var blob = storage.get(BlobId.of(bucket, objectKey));
      if (blob == null) return Optional.empty();
      return Optional.of(observeBlob(blob, bucket, objectKey, uploadId));
    } catch (StorageException failure) {
      if (failure.getCode() == 404) return Optional.empty();
      throw failure;
    }
  }

  @Override
  public long installFence(
      String bucket, String objectKey, UUID uploadId, OptionalLong expectedGeneration) {
    var info =
        BlobInfo.newBuilder(bucket, objectKey)
            .setContentType(ContractVault.DELETION_MARKER_CONTENT_TYPE)
            .setMetadata(
                Map.of(
                    ContractVault.ATTACHMENT_FENCE_UPLOAD_KEY,
                    uploadId.toString(),
                    ContractVault.ATTACHMENT_FENCE_KIND_KEY,
                    ContractVault.ATTACHMENT_FENCE_KIND))
            .build();
    var condition =
        expectedGeneration.isPresent()
            ? Storage.BlobTargetOption.generationMatch(expectedGeneration.getAsLong())
            : Storage.BlobTargetOption.doesNotExist();
    var created =
        observeBlob(storage.create(info, new byte[0], condition), bucket, objectKey, uploadId);
    if (!created.fence()) throw new DeletionProvenanceMismatch();
    return created.generation();
  }

  private static LiveObject observeBlob(Blob blob, String bucket, String key, UUID uploadId) {
    if (blob == null
        || !bucket.equals(blob.getBucket())
        || !key.equals(blob.getName())
        || blob.getGeneration() == null
        || blob.getGeneration() < 1) throw new DeletionProvenanceMismatch();
    var fence =
        ContractVault.DELETION_MARKER_CONTENT_TYPE.equals(blob.getContentType())
            && Long.valueOf(0).equals(blob.getSize());
    if (fence
        && (blob.getMetadata() == null
            || !uploadId
                .toString()
                .equals(blob.getMetadata().get(ContractVault.ATTACHMENT_FENCE_UPLOAD_KEY))
            || !ContractVault.ATTACHMENT_FENCE_KIND.equals(
                blob.getMetadata().get(ContractVault.ATTACHMENT_FENCE_KIND_KEY)))) {
      throw new DeletionProvenanceMismatch();
    }
    return new LiveObject(blob.getGeneration(), fence);
  }

  @Override
  public void delete(ObjectVersion object) {
    GcsExactGenerationDeletion.delete(storage, object);
  }
}
