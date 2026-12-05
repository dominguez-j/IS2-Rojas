package com.discordia.user.application.port.in;

import com.discordia.user.application.command.ConfigureDevicePinCommand;
import com.discordia.user.application.result.DevicePinRegistration;

public interface ConfigureDevicePinUseCase {
  DevicePinRegistration execute(ConfigureDevicePinCommand command);
}
