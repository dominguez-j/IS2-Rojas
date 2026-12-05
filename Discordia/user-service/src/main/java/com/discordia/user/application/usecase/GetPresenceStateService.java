package com.discordia.user.application.usecase;

import com.discordia.user.application.port.in.GetPresenceStateUseCase;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetPresenceStateService implements GetPresenceStateUseCase {
  private final UserRepositoryPort users;
  private final UserProfileRepositoryPort profiles;

  @Override
  @Transactional(readOnly = true)
  public Optional<UserProfileState> execute(String username) {
    Username owner = new Username(username);
    return users
        .findByUsername(owner)
        .filter(user -> user.deletedAt() == null && user.accountStatus() == AccountStatus.ACTIVE)
        .flatMap(user -> profiles.findProfileWithoutLogicalDeletionByOwnerUsername(owner))
        .map(UserProfile::state);
  }
}
