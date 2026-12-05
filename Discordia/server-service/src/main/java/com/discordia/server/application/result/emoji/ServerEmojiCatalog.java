package com.discordia.server.application.result.emoji;

import java.util.List;

/**
 * Emojis del servidor junto con la capacidad y si el viewer puede gestionarlos, para que la UI
 * muestre el contador y oculte la carga sin una consulta extra.
 */
public record ServerEmojiCatalog(
    List<ServerEmojiView> emojis, long used, int capacity, boolean canManage) {}
