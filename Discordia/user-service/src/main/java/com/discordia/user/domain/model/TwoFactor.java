package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.Objects;

/**
 * Segundo factor TOTP de una cuenta. Nace pendiente al generar el secreto y solo se activa cuando
 * el usuario confirma un código: así una app mal configurada no deja a nadie afuera de su cuenta.
 *
 * <p>{@code lastUsedStep} guarda la ventana de 30 segundos del último código aceptado para que un
 * código interceptado no pueda reutilizarse dentro de su propia ventana.
 */
public record TwoFactor(
    Username username,
    String secretCiphertext,
    boolean enabled,
    Long lastUsedStep,
    Instant createdAt,
    Instant enabledAt,
    Instant updatedAt) {

  public TwoFactor {
    Objects.requireNonNull(username, "username cannot be null");
    Objects.requireNonNull(createdAt, "createdAt cannot be null");
    if (secretCiphertext == null || secretCiphertext.isBlank()) {
      throw new IllegalArgumentException("secretCiphertext must not be blank");
    }
    if (enabled && enabledAt == null) {
      throw new IllegalArgumentException("an enabled second factor must have enabledAt");
    }
  }

  public static TwoFactor pending(Username username, String secretCiphertext, Instant now) {
    return new TwoFactor(username, secretCiphertext, false, null, now, null, null);
  }

  /** Reemplaza el secreto de una activación que nunca se confirmó. */
  public TwoFactor restart(String newSecretCiphertext, Instant now) {
    if (enabled) {
      throw new IllegalStateException("cannot restart an enabled second factor");
    }
    return new TwoFactor(username, newSecretCiphertext, false, null, createdAt, null, now);
  }

  public TwoFactor enable(long usedStep, Instant now) {
    return new TwoFactor(username, secretCiphertext, true, usedStep, createdAt, now, now);
  }

  public boolean acceptsStep(long step) {
    return lastUsedStep == null || step > lastUsedStep;
  }

  public TwoFactor registerUsedStep(long step, Instant now) {
    return new TwoFactor(username, secretCiphertext, enabled, step, createdAt, enabledAt, now);
  }

  @Override
  public String toString() {
    return "TwoFactor[username=" + username + ", enabled=" + enabled + "]";
  }
}
