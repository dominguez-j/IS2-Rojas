package com.discordia.server.application.result.emoji;

import com.discordia.server.domain.model.ServerEmoji;

/** Emoji del catálogo con su URL de lectura firmada; nula si todavía no tiene imagen validada. */
public record ServerEmojiView(ServerEmoji emoji, String imageUrl) {}
