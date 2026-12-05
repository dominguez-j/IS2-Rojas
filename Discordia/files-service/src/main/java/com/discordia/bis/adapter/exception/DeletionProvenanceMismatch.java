package com.discordia.bis.adapter.exception;

public final class DeletionProvenanceMismatch extends IllegalStateException {
  public DeletionProvenanceMismatch() {
    super("Object ownership or deletion fence could not be established");
  }
}
