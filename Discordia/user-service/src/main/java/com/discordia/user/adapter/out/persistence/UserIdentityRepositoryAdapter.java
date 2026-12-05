package com.discordia.user.adapter.out.persistence;

import com.discordia.user.application.port.out.FederatedIdentityRepositoryPort;
import com.discordia.user.domain.model.FederatedIdentity;
import com.discordia.user.domain.model.valueObject.Provider;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class UserIdentityRepositoryAdapter implements FederatedIdentityRepositoryPort {

  private final UserIdentityRepository repository;

  @Override
  public Optional<FederatedIdentity> findByProviderAndSubject(
      Provider provider, String providerSubject) {
    return repository
        .findByProviderAndProviderSubject(provider.value(), providerSubject)
        .map(this::toDomain);
  }

  @Override
  public FederatedIdentity save(FederatedIdentity identity) {
    return toDomain(repository.save(toEntity(identity)));
  }

  private UserIdentityEntity toEntity(FederatedIdentity identity) {
    return UserIdentityEntity.builder()
        .identityId(identity.identityId())
        .username(identity.username().value())
        .provider(identity.provider().value())
        .providerSubject(identity.providerSubject())
        .email(identity.email())
        .createdAt(identity.createdAt())
        .updatedAt(identity.updatedAt())
        .build();
  }

  private FederatedIdentity toDomain(UserIdentityEntity entity) {
    return new FederatedIdentity(
        entity.getIdentityId(),
        new Username(entity.getUsername()),
        new Provider(entity.getProvider()),
        entity.getProviderSubject(),
        entity.getEmail(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }
}
