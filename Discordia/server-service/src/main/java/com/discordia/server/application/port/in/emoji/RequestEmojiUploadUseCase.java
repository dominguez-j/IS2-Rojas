package com.discordia.server.application.port.in.emoji;

import com.discordia.server.application.command.emoji.RequestEmojiUploadCommand;
import com.discordia.server.application.result.emoji.EmojiUploadTicket;

public interface RequestEmojiUploadUseCase {
  EmojiUploadTicket execute(RequestEmojiUploadCommand command);
}
