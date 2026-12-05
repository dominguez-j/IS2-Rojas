package com.discordia.server.application.port.in.emoji;

import com.discordia.server.application.command.emoji.ApplyEmojiValidationCommand;

public interface ApplyEmojiValidationUseCase {
  void execute(ApplyEmojiValidationCommand command);
}
