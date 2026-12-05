package com.discordia.server.domain.model;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Palabra prohibida de un servidor: los mensajes que la contienen como palabra completa se
 * bloquean. La palabra se normaliza a minúsculas y sin espacios en los extremos al construirse, de
 * modo que la lista no distingue mayúsculas ni duplicados por diferencia de caso.
 */
public record ServerBlockedWord(UUID serverId, String word) {

  public static final int MAX_LENGTH = 64;

  public ServerBlockedWord {
    Objects.requireNonNull(serverId, "serverId");
    word = normalize(word);
  }

  public static ServerBlockedWord of(UUID serverId, String word) {
    return new ServerBlockedWord(serverId, word);
  }

  /** Forma canónica que se persiste y contra la que se compara: minúsculas y sin bordes. */
  public static String normalize(String word) {
    Objects.requireNonNull(word, "word");
    String normalized = word.trim().toLowerCase(Locale.ROOT);
    if (normalized.isEmpty()) {
      throw new IllegalArgumentException("Blocked word must not be empty");
    }
    return normalized;
  }
}
