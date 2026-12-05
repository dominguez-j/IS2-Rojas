package com.discordia.user.application.port.in;

import com.discordia.user.application.result.TwoFactorStatus;
import com.discordia.user.domain.model.valueObject.Username;

public interface GetTwoFactorStatusUseCase {
  TwoFactorStatus execute(Username username);
}
