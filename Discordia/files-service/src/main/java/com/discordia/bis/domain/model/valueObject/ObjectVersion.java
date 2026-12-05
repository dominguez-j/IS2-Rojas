package com.discordia.bis.domain.model.valueObject;

import com.discordia.bis.domain.exception.InvalidObjectVersion;

public record ObjectVersion(String bucket, String object, long generation) {
  public ObjectVersion {
    if (bucket == null
        || bucket.isBlank()
        || object == null
        || object.isBlank()
        || generation < 1) {
      throw new InvalidObjectVersion();
    }
  }
}
