package com.discordia.user;

import com.discordia.user.configuration.avatar.GcsProperties;
import com.discordia.user.configuration.secrets.*;

public final class AvatarVaultTestFixtures {
  private AvatarVaultTestFixtures() {}

  public static AvatarConfigVault avatarVault() {
    return new EnvironmentAvatarConfigVault(
        new GcsProperties(
            "test-pending", "test-validated", "signer@example.iam.gserviceaccount.com"),
        new AvatarConfigProperties(
            null, null, null, null, null, null, null, null, null, null, null, null, null, null,
            null, null));
  }

  public static AvatarConfigVault avatarVault(long signedUrlTtlSeconds) {
    return new EnvironmentAvatarConfigVault(
        new GcsProperties(
            "test-pending", "test-validated", "signer@example.iam.gserviceaccount.com"),
        new AvatarConfigProperties(
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            new AvatarConfigProperties.Signing(signedUrlTtlSeconds, 60L)));
  }
}
