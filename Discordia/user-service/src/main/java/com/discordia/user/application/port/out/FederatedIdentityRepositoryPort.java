package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.FederatedIdentity;
import com.discordia.user.domain.model.valueObject.Provider;
import java.util.Optional;

public interface FederatedIdentityRepositoryPort {
  Optional<FederatedIdentity> findByProviderAndSubject(Provider provider, String providerSubject);

  FederatedIdentity save(FederatedIdentity identity);
}
