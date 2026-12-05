package com.discordia.user.application.port.in;

import com.discordia.user.application.result.TwoFactorSetup;
import com.discordia.user.domain.model.valueObject.Username;

public interface StartTwoFactorSetupUseCase {
  TwoFactorSetup execute(Username username);
}
