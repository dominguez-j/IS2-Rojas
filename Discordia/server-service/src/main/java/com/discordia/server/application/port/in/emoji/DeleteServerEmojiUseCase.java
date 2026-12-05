package com.discordia.server.application.port.in.emoji;

import com.discordia.server.application.command.emoji.DeleteServerEmojiCommand;

public interface DeleteServerEmojiUseCase {
  void execute(DeleteServerEmojiCommand command);
}
