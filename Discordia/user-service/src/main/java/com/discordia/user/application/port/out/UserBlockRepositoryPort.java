package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.UserBlock;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;

public interface UserBlockRepositoryPort {
  /** Indica si existe un bloqueo en cualquiera de las dos direcciones. */
  boolean existsEitherDirection(Username first, Username second);

  boolean exists(Username blocker, Username blocked);

  List<UserBlock> findByBlocker(Username blocker);

  UserBlock save(UserBlock block);

  /** Elimina la relación si existe; es idempotente. */
  void delete(Username blocker, Username blocked);
}
