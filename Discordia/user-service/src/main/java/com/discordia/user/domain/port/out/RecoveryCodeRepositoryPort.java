package com.discordia.user.domain.port.out;

import com.discordia.user.domain.model.RecoveryCode;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;

public interface RecoveryCodeRepositoryPort {
  List<RecoveryCode> findUnusedByUsername(Username username);

  /** Reemplaza la lista completa: los códigos anteriores dejan de servir. */
  void replaceAll(Username username, List<RecoveryCode> codes);

  void save(RecoveryCode code);

  void deleteByUsername(Username username);
}
