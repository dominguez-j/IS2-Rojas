package com.discordia.user.domain.port.out;

import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;

public interface AvatarSettingsRepositoryPort {
  Optional<AvatarSettings> findByOwner(Username owner);

  void save(AvatarSettings settings);
}
