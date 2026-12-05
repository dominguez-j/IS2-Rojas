package com.discordia.server.application.port.in.icon;

import com.discordia.server.application.command.icon.UpdateServerIconCropCommand;
import com.discordia.server.application.result.icon.ServerIconView;

public interface UpdateServerIconCropUseCase {
  ServerIconView execute(UpdateServerIconCropCommand command);
}
