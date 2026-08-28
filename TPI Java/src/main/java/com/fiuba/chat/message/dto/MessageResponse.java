package com.fiuba.chat.message.dto;

import com.fiuba.chat.message.Message;
import java.time.Instant;

public record MessageResponse(
        Long id,
        Long channelId,
        Long authorId,
        String content,
        Instant createdAt,
        Instant editedAt) {

    public static MessageResponse fromEntity(Message message) {
        return new MessageResponse(
                message.getId(),
                message.getChannel().getId(),
                message.getAuthorId(),
                message.getContent(),
                message.getCreatedAt(),
                message.getEditedAt());
    }
}
