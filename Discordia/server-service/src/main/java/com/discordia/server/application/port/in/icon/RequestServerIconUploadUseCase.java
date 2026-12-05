package com.discordia.server.application.port.in.icon;

import com.discordia.server.application.command.icon.RequestServerIconUploadCommand;
import com.discordia.server.application.result.icon.ServerIconUploadTicket;

public interface RequestServerIconUploadUseCase {
  ServerIconUploadTicket execute(RequestServerIconUploadCommand command);
}
