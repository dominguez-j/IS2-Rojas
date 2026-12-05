package com.discordia.server.application.port.in.emoji;

import com.discordia.server.application.command.emoji.ConfirmEmojiFileDeletionCommand;

public interface ConfirmEmojiFileDeletionUseCase {
  void execute(ConfirmEmojiFileDeletionCommand command);
}
