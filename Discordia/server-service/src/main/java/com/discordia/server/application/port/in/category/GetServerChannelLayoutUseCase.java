package com.discordia.server.application.port.in.category;

import com.discordia.server.application.command.category.GetServerChannelLayoutCommand;
import com.discordia.server.application.result.category.ServerChannelLayout;

public interface GetServerChannelLayoutUseCase {
  ServerChannelLayout execute(GetServerChannelLayoutCommand command);
}
