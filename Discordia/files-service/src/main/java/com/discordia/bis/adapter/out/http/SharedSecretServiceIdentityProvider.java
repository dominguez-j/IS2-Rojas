package com.discordia.bis.adapter.out.http;

import com.discordia.bis.application.port.out.SecretVault;
import com.discordia.bis.application.port.out.ServiceIdentityProvider;
import com.discordia.bis.configuration.exception.InvalidWorkerConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.message-upload.download.enabled", havingValue = "true")
public final class SharedSecretServiceIdentityProvider implements ServiceIdentityProvider {
  private final String secret;

  public SharedSecretServiceIdentityProvider(SecretVault secrets) {
    secret = secrets.internalServiceSecret();
    if (secret.length() < 32 || secret.isBlank()) throw new InvalidWorkerConfiguration();
  }

  @Override
  public String authorizationHeader() {
    return "Internal " + secret;
  }
}
