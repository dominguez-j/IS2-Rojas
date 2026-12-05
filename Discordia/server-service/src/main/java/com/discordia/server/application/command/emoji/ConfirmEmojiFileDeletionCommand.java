package com.discordia.server.application.command.emoji;

import java.util.UUID;

/** Confirmación del servicio de imágenes de que borró los archivos de un emoji. */
public record ConfirmEmojiFileDeletionCommand(UUID deletionId, UUID emojiId, long requestNo) {}
