package com.discordia.server.application.command.emoji;

import java.util.UUID;

/** Resultado del servicio de imágenes para un emoji; en un rechazo solo viene el motivo. */
public record ApplyEmojiValidationCommand(
    UUID emojiId,
    boolean approved,
    String validatedObject,
    String contentType,
    long sizeBytes,
    String reason) {}
