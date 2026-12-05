package com.discordia.gateway.identity;

/** Describes the failed stage without carrying potentially sensitive provider diagnostics. */
public final class ServiceIdentityIssuanceException extends RuntimeException {
  public enum Stage {
    SOURCE_IDENTITY,
    TOKEN_EXCHANGE,
    TARGET_IDENTITY
  }

  private final Stage stage;

  ServiceIdentityIssuanceException(Stage stage) {
    super("Service identity issuance failed at " + stage);
    this.stage = stage;
  }

  public Stage stage() {
    return stage;
  }
}
