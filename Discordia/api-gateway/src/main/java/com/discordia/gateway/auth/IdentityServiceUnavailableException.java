package com.discordia.gateway.auth;

public class IdentityServiceUnavailableException extends RuntimeException {
  IdentityServiceUnavailableException(Throwable cause) {
    super("identity_service_unavailable", cause);
  }
}
