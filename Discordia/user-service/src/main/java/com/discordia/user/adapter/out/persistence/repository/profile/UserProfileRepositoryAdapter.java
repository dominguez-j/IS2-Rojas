package com.discordia.user.adapter.out.persistence.repository.profile;

import com.discordia.user.adapter.out.persistence.mapper.profile.UserProfileMapper;
import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Implementa la persistencia del perfil mediante JPA sin exponer entidades JPA al núcleo. */
@Repository
@RequiredArgsConstructor
public class UserProfileRepositoryAdapter implements UserProfileRepositoryPort {
  private final UserProfileRepository profileJpaRepository;
  private final UserProfileMapper profilePersistenceMapper;

  @Override
  public UserProfile saveProfile(UserProfile userProfileToPersist) {
    var profileEntityToPersist =
        profilePersistenceMapper.mapProfileToPersistenceEntity(userProfileToPersist);
    var persistedProfileEntity = profileJpaRepository.save(profileEntityToPersist);
    return profilePersistenceMapper.reconstructProfileFromPersistence(persistedProfileEntity);
  }

  @Override
  public Optional<UserProfile> findProfileWithoutLogicalDeletionByOwnerUsername(
      Username profileOwnerUsername) {
    return profileJpaRepository
        .findByUsernameIgnoreCaseAndDeletedAtIsNull(profileOwnerUsername.value())
        .map(profilePersistenceMapper::reconstructProfileFromPersistence);
  }
}
