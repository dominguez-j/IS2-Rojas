package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.adapter.exception.DestinationProvenanceMismatch;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.cloud.storage.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Escribe solo si falta y recupera por procedencia exacta; nunca reemplaza un fence. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class GcsThumbnailStorage implements ThumbnailStorage {
  private final Storage storage;

  @Override
  public Optional<ThumbnailOutput> find(ThumbnailJob job) {
    var blob = storage.get(BlobId.of(job.source().bucket(), job.destinationObject()));
    return Optional.ofNullable(blob).map(value -> verified(job, value));
  }

  @Override
  public ThumbnailOutput write(ThumbnailJob job, ThumbnailContent content) {
    var metadata = provenance(job);
    metadata.put("bis-thumbnail-width", Integer.toString(content.width()));
    metadata.put("bis-thumbnail-height", Integer.toString(content.height()));
    var info =
        BlobInfo.newBuilder(job.source().bucket(), job.destinationObject())
            .setContentType(ContractVault.THUMBNAIL_CONTENT_TYPE)
            .setMetadata(metadata)
            .build();
    try {
      return verified(
          job, storage.create(info, content.bytes(), Storage.BlobTargetOption.doesNotExist()));
    } catch (StorageException failure) {
      if (failure.getCode() != 412) throw failure;
      return find(job).orElseThrow(DestinationProvenanceMismatch::new);
    }
  }

  private ThumbnailOutput verified(ThumbnailJob job, Blob blob) {
    var metadata = blob.getMetadata();
    if (blob.getGeneration() == null
        || blob.getGeneration() < 1
        || blob.getSize() == null
        || blob.getSize() < 1
        || blob.getSize() > job.recipe().maxBytes()
        || !job.source().bucket().equals(blob.getBucket())
        || !job.destinationObject().equals(blob.getName())
        || !ContractVault.THUMBNAIL_CONTENT_TYPE.equals(blob.getContentType())
        || metadata == null
        || !metadata.entrySet().containsAll(provenance(job).entrySet()))
      throw new DestinationProvenanceMismatch();
    try {
      return new ThumbnailOutput(
          new ObjectVersion(blob.getBucket(), blob.getName(), blob.getGeneration()),
          blob.getSize(),
          Integer.parseInt(metadata.get("bis-thumbnail-width")),
          Integer.parseInt(metadata.get("bis-thumbnail-height")));
    } catch (NumberFormatException invalid) {
      throw new DestinationProvenanceMismatch();
    }
  }

  private Map<String, String> provenance(ThumbnailJob job) {
    var result = new HashMap<String, String>();
    result.put("bis-object-kind", "thumbnail");
    result.put("bis-upload-id", job.uploadId().toString());
    result.put("bis-source-bucket", job.original().bucket());
    result.put("bis-source-object", job.original().object());
    result.put("bis-source-generation", Long.toString(job.original().generation()));
    result.put("bis-thumbnail-source-bucket", job.source().bucket());
    result.put("bis-thumbnail-source-object", job.source().object());
    result.put("bis-thumbnail-source-generation", Long.toString(job.source().generation()));
    result.put("bis-thumbnail-recipe", job.recipe().identity());
    return result;
  }
}
