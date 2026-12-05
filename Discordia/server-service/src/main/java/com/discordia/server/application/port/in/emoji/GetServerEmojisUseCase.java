package com.discordia.server.application.port.in.emoji;

import com.discordia.server.application.command.emoji.GetServerEmojisCommand;
import com.discordia.server.application.result.emoji.ServerEmojiCatalog;

public interface GetServerEmojisUseCase {
  ServerEmojiCatalog execute(GetServerEmojisCommand command);
}
