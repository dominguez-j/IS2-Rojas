package com.discordia.user.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserIdentityRepository extends JpaRepository<UserIdentityEntity, UUID> {
  Optional<UserIdentityEntity> findByProviderAndProviderSubject(
      String provider, String providerSubject);
}
