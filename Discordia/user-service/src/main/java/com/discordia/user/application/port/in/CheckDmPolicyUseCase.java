package com.discordia.user.application.port.in;

import com.discordia.user.application.result.DmPolicy;
import com.discordia.user.domain.model.valueObject.Username;

public interface CheckDmPolicyUseCase {
  DmPolicy execute(Username sender, Username recipient);
}
