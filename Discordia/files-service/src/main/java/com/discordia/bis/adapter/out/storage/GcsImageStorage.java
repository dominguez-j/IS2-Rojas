package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.adapter.exception.DestinationProvenanceMismatch;
import com.discordia.bis.adapter.exception.IncompleteImageDownload;
import com.discordia.bis.adapter.exception.InvalidPromotion;
import com.discordia.bis.adapter.exception.SourceBucketDenied;
import com.discordia.bis.adapter.exception.SourceGenerationUnavailable;
import com.discordia.bis.adapter.out.logging.FailureDiagnostics;
import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ImageStorage;
import com.discordia.bis.domain.exception.InvalidImageApproval;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Slf4j
@Component
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class GcsImageStorage implements ImageStorage {
  private final Storage storage;
  private final String pendingBucket;
  private final String validatedBucket;

  /** {@inheritDoc} */
  @Autowired
  public GcsImageStorage(Storage storage, ConfigVault config) {
    this(storage, config.pendingBucket(), config.validatedBucket());
  }

  @Override
  public SourceImage read(ObjectVersion source) {
    requireSource(source);
    return observe("READ", () -> readGeneration(source));
  }

  private SourceImage readGeneration(ObjectVersion source) {
    var id = BlobId.of(source.bucket(), source.object(), source.generation());
    var blob = storage.get(id, Storage.BlobGetOption.generationMatch(source.generation()));
    if (blob == null || blob.getSize() == null) {
      throw new SourceGenerationUnavailable();
    }
    long size = blob.getSize();
    // El tipo sale del nombre pendiente; uno desconocido se acota al mayor y la inspección lo
    // rechaza.
    long maxBytes =
        UploadKind.ofPendingObject(source.object())
            .map(UploadKind::getMaxBytes)
            .orElse(UploadKind.largestMaxBytes());
    if (size <= 0 || size > maxBytes) {
      return new SourceImage(size, new byte[0]);
    }
    try (var channel =
        storage.reader(id, Storage.BlobSourceOption.generationMatch(source.generation()))) {
      var output = new ByteArrayOutputStream((int) size);
      var buffer = ByteBuffer.allocate(8192);
      while (output.size() <= maxBytes) {
        buffer.clear();
        buffer.limit((int) Math.min(buffer.capacity(), maxBytes + 1 - output.size()));
        int n = channel.read(buffer);
        if (n < 0) {
          break;
        }
        if (n == 0) {
          throw new IncompleteImageDownload();
        }
        output.write(buffer.array(), 0, n);
      }
      if (output.size() != size) {
        throw new IncompleteImageDownload();
      }
      return new SourceImage(size, output.toByteArray());
    } catch (IOException failure) {
      throw new IncompleteImageDownload(failure);
    }
  }

  /** {@inheritDoc} */
  @Override
  public ObjectVersion promote(
      ImageUpload upload, String destinationBucket, ImageValidation validation) {
    requireSource(upload.source());
    requireValidDestination(destinationBucket);
    requireValidImage(validation);
    return observe("COPY", () -> copyAndVerify(upload, destinationBucket, validation));
  }

  private ObjectVersion copyAndVerify(
      ImageUpload upload, String destinationBucket, ImageValidation validation) {
    var source = upload.source();
    var provenance =
        Map.of(
            "bis-upload-id",
            upload.id().toString(),
            "bis-source-bucket",
            source.bucket(),
            "bis-source-object",
            source.object(),
            "bis-source-generation",
            Long.toString(source.generation()));
    var target =
        BlobInfo.newBuilder(destinationBucket, upload.destinationObject())
            .setContentType(validation.getContentType().orElseThrow(InvalidImageApproval::new))
            .setMetadata(provenance)
            .build();
    Blob copied;
    try {
      copied =
          storage
              .copy(
                  Storage.CopyRequest.newBuilder()
                      .setSource(BlobId.of(source.bucket(), source.object(), source.generation()))
                      .setSourceOptions(
                          Storage.BlobSourceOption.generationMatch(source.generation()))
                      .setTarget(target, Storage.BlobTargetOption.doesNotExist())
                      .build())
              .getResult();
    } catch (StorageException failure) {
      if (failure.getCode() != 412) {
        throw failure;
      }
      copied = storage.get(BlobId.of(destinationBucket, upload.destinationObject()));
    }
    if (copied == null
        || copied.getGeneration() == null
        || copied.getGeneration() < 1
        || !destinationBucket.equals(copied.getBucket())
        || !upload.destinationObject().equals(copied.getName())
        || !provenance.equals(copied.getMetadata())
        || copied.getSize() == null
        || copied.getSize() != validation.getSizeBytes()
        || !validation
            .getContentType()
            .orElseThrow(InvalidImageApproval::new)
            .equals(copied.getContentType())) {
      throw new DestinationProvenanceMismatch();
    }
    return new ObjectVersion(copied.getBucket(), copied.getName(), copied.getGeneration());
  }

  private <T> T observe(String operation, Supplier<T> action) {
    try {
      return action.get();
    } catch (StorageException failure) {
      var entry =
          log.atWarn()
              .addKeyValue("event.action", "gcs.operation.failed")
              .addKeyValue("error.code", "GCS_OPERATION_FAILED")
              .addKeyValue("error.type", failure.getClass().getSimpleName())
              .addKeyValue("storage_operation", operation)
              .addKeyValue(
                  "storage_bucket_format",
                  FailureDiagnostics.bucketFormat(
                      operation.equals("READ") ? pendingBucket : validatedBucket));
      FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
      entry.log("GCS operation failed; inspect the sanitized reason and request configuration");
      throw failure;
    }
  }

  /** Valida que el bucket de destino sea el de objetos válidos. Si no, lanza InvalidPromotion. */
  private void requireValidDestination(String destinationBucket) {
    if (!validatedBucket.equals(destinationBucket)) {
      throw new InvalidPromotion();
    }
  }

  /** Valida que la validación de la imagen sea positiva. Si no, lanza InvalidPromotion. */
  private void requireValidImage(ImageValidation validation) {
    if (!validation.isApproved()) {
      throw new InvalidPromotion();
    }
  }

  /**
   * Valida que el bucket de origen sea el de objetos pendientes. Si no, lanza SourceBucketDenied.
   */
  private void requireSource(ObjectVersion source) {
    if (!pendingBucket.equals(source.bucket())) {
      throw new SourceBucketDenied();
    }
  }
}
