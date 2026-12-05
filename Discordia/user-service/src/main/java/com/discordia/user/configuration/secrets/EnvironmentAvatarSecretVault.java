package com.discordia.user.configuration.secrets;

import com.discordia.user.domain.contract.AvatarContractVault;
import com.google.auth.oauth2.GoogleCredentials;
import java.io.IOException;
import java.util.List;

/** Delega en ADC; no conserva ni registra secretos serializados. */
public final class EnvironmentAvatarSecretVault implements AvatarSecretVault {
  @Override
  public GoogleCredentials googleCredentials() throws IOException {
    return GoogleCredentials.getApplicationDefault()
        .createScoped(List.of(AvatarContractVault.GOOGLE_SCOPE));
  }
}
