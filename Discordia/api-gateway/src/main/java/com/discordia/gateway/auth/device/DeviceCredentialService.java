package com.discordia.gateway.auth.device;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;
import reactor.core.publisher.Mono;

public class DeviceCredentialService {

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final Pattern CREDENTIAL = Pattern.compile("[a-zA-Z0-9_-]{43}");

  public record IssuedDevice(
      DeviceAccountsRepository.Installation installation, String credential) {
    @Override
    public String toString() {
      return "IssuedDevice[installation=" + installation + "]";
    }
  }

  private final DeviceAccountsRepository repository;
  private final Duration ttl;

  DeviceCredentialService(DeviceAccountsRepository repository, Duration ttl) {
    if (ttl.toSeconds() < 1 || ttl.getNano() != 0) {
      throw new IllegalArgumentException(
          "DEVICE_CONTEXT_TTL debe ser positivo y en segundos enteros");
    }
    this.repository = repository;
    this.ttl = ttl;
  }

  public Mono<IssuedDevice> issue() {
    return Mono.defer(
        () -> {
          byte[] randomBytes = new byte[32];
          RANDOM.nextBytes(randomBytes);
          String credential = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
          return repository
              .create(hash(credential), ttl)
              .map(installation -> new IssuedDevice(installation, credential));
        });
  }

  public Mono<DeviceAccountsRepository.Installation> resolve(String credential) {
    if (credential == null || !CREDENTIAL.matcher(credential).matches()) {
      return Mono.empty();
    }
    return repository.resolve(hash(credential));
  }

  /** Extend only after an authenticated use of the installation context. */
  public Mono<DeviceAccountsRepository.Installation> extend(UUID verifiedInstallationId) {
    return repository.extend(verifiedInstallationId, ttl);
  }

  private static byte[] hash(String credential) {
    try {
      return MessageDigest.getInstance("SHA-256")
          .digest(credential.getBytes(StandardCharsets.US_ASCII));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is unavailable", e);
    }
  }
}
