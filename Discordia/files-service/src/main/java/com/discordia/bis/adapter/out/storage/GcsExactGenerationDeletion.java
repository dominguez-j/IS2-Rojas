package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;

final class GcsExactGenerationDeletion {
  private GcsExactGenerationDeletion() {}

  static void delete(Storage storage, ObjectVersion object) {
    try {
      storage.delete(
          BlobId.of(object.bucket(), object.object(), object.generation()),
          Storage.BlobSourceOption.generationMatch(object.generation()));
    } catch (StorageException failure) {
      if (failure.getCode() != 404) throw failure;
    }
  }
}
