package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidDeletionRequest;

/** Ubicación de un objeto administrado por BIS; no exige que exista ni conocer su generación. */
public record ObjectLocation(String bucket, String object) {
  public ObjectLocation {
    if (bucket == null || bucket.isBlank() || object == null || object.isBlank())
      throw new InvalidDeletionRequest();
  }
}
