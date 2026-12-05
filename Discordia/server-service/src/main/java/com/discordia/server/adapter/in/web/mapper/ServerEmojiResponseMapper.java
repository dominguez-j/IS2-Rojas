package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.emoji.EmojiUploadResponse;
import com.discordia.server.adapter.in.web.dto.emoji.ServerEmojiResponse;
import com.discordia.server.adapter.in.web.dto.emoji.ServerEmojisResponse;
import com.discordia.server.application.result.emoji.EmojiUploadTicket;
import com.discordia.server.application.result.emoji.ServerEmojiCatalog;
import com.discordia.server.application.result.emoji.ServerEmojiView;
import com.discordia.server.domain.model.ServerEmoji;
import org.springframework.stereotype.Component;

/** Traduce los emojis del servidor a los DTO de la API. */
@Component
public class ServerEmojiResponseMapper {

  public ServerEmojisResponse toResponse(ServerEmojiCatalog catalog) {
    return new ServerEmojisResponse(
        catalog.emojis().stream().map(this::toResponse).toList(),
        catalog.used(),
        catalog.capacity(),
        catalog.canManage());
  }

  public EmojiUploadResponse toResponse(EmojiUploadTicket ticket) {
    var upload = ticket.upload();
    return new EmojiUploadResponse(
        toResponse(ticket.emoji(), null),
        new EmojiUploadResponse.Upload(
            upload.url(), "PUT", upload.headers(), upload.expiresAt().toString()));
  }

  private ServerEmojiResponse toResponse(ServerEmojiView view) {
    return toResponse(view.emoji(), view.imageUrl());
  }

  private ServerEmojiResponse toResponse(ServerEmoji emoji, String imageUrl) {
    return new ServerEmojiResponse(
        emoji.emojiId(),
        emoji.name(),
        emoji.status().name(),
        imageUrl,
        emoji.isAvailable(),
        emoji.rejectionReason(),
        emoji.createdBy(),
        emoji.createdAt().toString());
  }
}
