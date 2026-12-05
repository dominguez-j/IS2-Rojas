package com.discordia.user.application.port.out;

import com.discordia.user.application.result.FederatedUserInfo;

public interface FederatedIdentityProviderPort {
  FederatedUserInfo verify(String provider, String idToken);
}
