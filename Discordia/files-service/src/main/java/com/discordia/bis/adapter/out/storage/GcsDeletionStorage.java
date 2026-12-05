package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.adapter.exception.DeletionProvenanceMismatch;
import com.discordia.bis.adapter.exception.GcsDeletionFailure;
import com.discordia.bis.adapter.out.logging.FailureDiagnostics;
import com.discordia.bis.application.model.valueObject.DeletionWork;
import com.discordia.bis.application.model.valueObject.ObjectLocation;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.DeletionStorage;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class GcsDeletionStorage implements DeletionStorage {
  public static final String FENCE_TYPE = ContractVault.DELETION_MARKER_CONTENT_TYPE;
  private final Storage storage;

  @Override
  public void fence(DeletionWork work) {
    for (var location : work.locations()) {
      installFence(location.bucket(), location.object(), work, work.requiresProvenance(location));
    }
  }

  /**
   * Conserva un marcador válido del mismo upload o lo instala mediante una escritura condicionada:
   * exige ausencia si no había objeto vivo, o la generación observada si reemplaza una imagen. Una
   * carrera o procedencia ajena impide la escritura; no se fija la generación del marcador.
   */
  private void installFence(String bucket, String key, DeletionWork work, boolean validated) {
    Blob current =
        observe("READ_BEFORE_FENCE", bucket, key, work, () -> storage.get(BlobId.of(bucket, key)));
    if (current != null
        && (current.getGeneration() == null
            || current.getGeneration() < 1
            || !bucket.equals(current.getBucket())
            || !key.equals(current.getName()))) throw new DeletionProvenanceMismatch();
    if (isFence(current, bucket, key, work)) return;
    if (current != null && validated) requireOwnedCopy(current, work);
    var marker =
        BlobInfo.newBuilder(bucket, key)
            .setContentType(FENCE_TYPE)
            .setMetadata(fenceMetadata(work))
            .build();
    var condition =
        current == null
            ? Storage.BlobTargetOption.doesNotExist()
            : Storage.BlobTargetOption.generationMatch(current.getGeneration());
    Blob created =
        observe(
            "WRITE_FENCE", bucket, key, work, () -> storage.create(marker, new byte[0], condition));
    if (!isFence(created, bucket, key, work)) throw new DeletionProvenanceMismatch();
  }

  @Override
  public void deleteAuthorizedVersions(DeletionWork work) {
    requireFences(work);
    for (var location : work.locations())
      deleteVersions(location.bucket(), location.object(), work, work.requiresProvenance(location));
    requireFences(work);
  }

  private void deleteVersions(String bucket, String key, DeletionWork work, boolean validated) {
    try {
      for (Blob blob :
          storage
              .list(
                  bucket, Storage.BlobListOption.prefix(key), Storage.BlobListOption.versions(true))
              .iterateAll()) {
        if (!key.equals(blob.getName())) continue;
        if (isFence(blob, bucket, key, work)) continue;
        if (validated) requireOwnedCopy(blob, work);
        var version = new ObjectVersion(blob.getBucket(), blob.getName(), blob.getGeneration());
        requireScope(version, work);
        delete(version, work);
      }
    } catch (StorageException failure) {
      throw storageFailure("LIST_VERSIONS", failure, bucket, key, work);
    }
  }

  /**
   * Exige un marcador vivo válido del mismo upload en cada ubicación antes y después de limpiar
   * versiones. No privilegia un destino ni exige continuidad de una generación de marcador.
   */
  private void requireFences(DeletionWork work) {
    for (var location : work.locations()) {
      Blob live =
          observe(
              "VERIFY_FENCE",
              location.bucket(),
              location.object(),
              work,
              () -> storage.get(BlobId.of(location.bucket(), location.object())));
      if (!isFence(live, location.bucket(), location.object(), work))
        throw new DeletionProvenanceMismatch();
    }
  }

  private void delete(ObjectVersion version, DeletionWork work) {
    try {
      GcsExactGenerationDeletion.delete(storage, version);
    } catch (StorageException failure) {
      throw storageFailure("DELETE_VERSION", failure, version.bucket(), version.object(), work);
    }
  }

  private static <T> T observe(
      String operation, String bucket, String key, DeletionWork work, Supplier<T> action) {
    try {
      return action.get();
    } catch (StorageException failure) {
      throw storageFailure(operation, failure, bucket, key, work);
    }
  }

  private static GcsDeletionFailure storageFailure(
      String operation, StorageException failure, String bucket, String key, DeletionWork work) {
    var fields = new LinkedHashMap<>(FailureDiagnostics.describe(failure));
    fields.remove("provider_status_code");
    fields.put("upload_id", work.uploadId());
    fields.put("deletion_id", work.deletionId());
    fields.put("storage_bucket_format", FailureDiagnostics.bucketFormat(bucket));
    fields.put("storage_bucket_length", bucket.length());
    fields.put(
        "storage_object_kind",
        key.equals(work.pendingObject())
            ? "PENDING"
            : key.equals(work.destinationObject()) ? work.kind().name() : "THUMBNAIL");
    return new GcsDeletionFailure(operation, failure, fields);
  }

  /*
   * Valida que un ObjectVersion pertenezca a las location de un work
   * */
  private void requireScope(ObjectVersion version, DeletionWork work) {
    if (!work.locations().contains(new ObjectLocation(version.bucket(), version.object())))
      throw new DeletionProvenanceMismatch();
  }

  /*
   * Verifica que el formato del blob tenga sentido pero también que corresponda al work pasado,
   * que las locations del work coincidan con el blob
   * */
  private void requireOwnedCopy(Blob blob, DeletionWork work) {
    if (blob.getGeneration() == null
        || blob.getGeneration() < 1
        || blob.getMetadata() == null
        || !work.locations().contains(new ObjectLocation(blob.getBucket(), blob.getName()))
        || !work.requiresProvenance(new ObjectLocation(blob.getBucket(), blob.getName()))
        || !work.uploadId().toString().equals(blob.getMetadata().get("bis-upload-id"))
        || work.locations().stream()
            .noneMatch(
                source ->
                    source.object().equals(work.pendingObject())
                        && source.bucket().equals(blob.getMetadata().get("bis-source-bucket"))
                        && source.object().equals(blob.getMetadata().get("bis-source-object")))
        || !positiveGeneration(blob.getMetadata().get("bis-source-generation")))
      throw new DeletionProvenanceMismatch();
  }

  /**
   * Una copia propia debe indicar una generación de origen positiva, aunque perfiles nunca la haya
   * conocido
   */
  private static boolean positiveGeneration(String value) {
    try {
      return value != null && Long.parseLong(value) > 0;
    } catch (NumberFormatException invalidGeneration) {
      return false;
    }
  }

  /*
   * rea la metadata de un fence/placeholder
   * */
  private static Map<String, String> fenceMetadata(DeletionWork work) {
    return Map.of(
        "bis-object-kind",
        "deletion-fence",
        "bis-upload-id",
        work.uploadId().toString(),
        "bis-deletion-id",
        work.deletionId().toString());
  }

  /*
   * Veriica que el Blob, la representación del objeto en GCS, sea un fence/placeholder. Revisa
   * tamaño y metadata.
   * */
  private static boolean isFence(Blob blob, String bucket, String key, DeletionWork work) {
    return blob != null
        && blob.getGeneration() != null
        && blob.getGeneration() > 0
        && blob.getSize() != null
        && blob.getSize() == 0
        && FENCE_TYPE.equals(blob.getContentType())
        && bucket.equals(blob.getBucket())
        && key.equals(blob.getName())
        && blob.getMetadata() != null
        && "deletion-fence".equals(blob.getMetadata().get("bis-object-kind"))
        && work.uploadId().toString().equals(blob.getMetadata().get("bis-upload-id"))
        && blob.getMetadata().get("bis-deletion-id") != null;
  }
}
