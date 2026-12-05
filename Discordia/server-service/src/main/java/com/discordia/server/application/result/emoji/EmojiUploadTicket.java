package com.discordia.server.application.result.emoji;

import com.discordia.server.domain.model.ServerEmoji;

/** Emoji pendiente recién reservado y el permiso para subir su archivo. */
public record EmojiUploadTicket(ServerEmoji emoji, SignedEmojiUpload upload) {}
