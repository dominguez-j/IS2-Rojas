package com.discordia.gateway.auth;

public class FederatedProviderUnavailableException extends RuntimeException {
  FederatedProviderUnavailableException(Throwable cause) {
    super("federated_provider_unavailable", cause);
  }
}
