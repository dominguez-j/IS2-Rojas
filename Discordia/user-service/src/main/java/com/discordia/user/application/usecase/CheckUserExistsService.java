package com.discordia.user.application.usecase;

import com.discordia.user.application.port.in.CheckUserExistsUseCase;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.valueObject.Username;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Implementación de la consulta de existencia usada por Messaging para los DMs. */
@Service
@RequiredArgsConstructor
public class CheckUserExistsService implements CheckUserExistsUseCase {
  private final UserRepositoryPort userRepositoryPort;

  @Override
  public boolean execute(String username) {
    return userRepositoryPort
        .findByUsername(new Username(username))
        .filter(user -> user.deletedAt() == null && user.accountStatus() == AccountStatus.ACTIVE)
        .isPresent();
  }
}
