package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.PasswordRecovery;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.Optional;

public interface PasswordRecoveryRepositoryPort {
  PasswordRecovery save(PasswordRecovery recovery);

  Optional<PasswordRecovery> findByTokenHashForUpdate(String tokenHash);

  long countCreatedSince(Username username, Instant since);

  void invalidateActiveForUser(Username username, Instant usedAt);
}
