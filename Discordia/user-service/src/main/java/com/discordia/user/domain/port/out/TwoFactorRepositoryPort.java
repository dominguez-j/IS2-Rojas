package com.discordia.user.domain.port.out;

import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;

public interface TwoFactorRepositoryPort {
  Optional<TwoFactor> findByUsername(Username username);

  /**
   * Bloquea la fila: dos verificaciones simultáneas no pueden aceptar el mismo código TOTP ni
   * gastar dos veces el mismo código de recuperación.
   */
  Optional<TwoFactor> findByUsernameForUpdate(Username username);

  void save(TwoFactor twoFactor);

  void deleteByUsername(Username username);
}
