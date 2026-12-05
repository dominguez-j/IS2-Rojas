package com.discordia.bis.application.port.out;

import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/** Fences and deletes only the exact reserved attachment object. */
public interface AttachmentCleanupStorage {
  /** Live generation and whether it is the verified marker of the reservation. */
  record LiveObject(long generation, boolean fence) {}

  /**
   * @param bucket attachment bucket
   * @param objectKey reserved object key
   * @param uploadId owner of the reserved key
   * @return exact live generation and marker status, or empty for an absent key
   * @throws IllegalStateException if a marker has incompatible provenance
   */
  Optional<LiveObject> observe(String bucket, String objectKey, UUID uploadId);

  /**
   * Writes an empty marker only if the observed generation still matches.
   *
   * @param bucket attachment bucket
   * @param objectKey reserved object key
   * @param uploadId marker owner
   * @param expectedGeneration replacement generation, or empty to require an absent key
   * @return the verified marker generation
   * @throws RuntimeException on a failed storage precondition or an incompatible result
   */
  long installFence(
      String bucket, String objectKey, UUID uploadId, OptionalLong expectedGeneration);

  /**
   * @param object exact generation to delete; an absent generation is already resolved
   */
  void delete(ObjectVersion object);
}
