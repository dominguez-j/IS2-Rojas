package com.discordia.server.application.usecase.server;

import com.discordia.server.domain.model.ServerBlockedWord;
import com.modernmt.text.profanity.dictionary.Dictionary;
import com.modernmt.text.profanity.dictionary.Profanity;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * Términos iniciales proporcionados por el diccionario de la librería de moderación.
 *
 * <p>La lista se materializa al crear el servidor y luego queda bajo control del propietario.
 */
final class LibraryBlockedWords {

  private static final String DICTIONARY_RESOURCE_PREFIX =
      "/com/modernmt/text/profanity/dictionary.";
  private static final String PRIMARY_LANGUAGE = "es";
  private static final String FALLBACK_LANGUAGE = "en";
  private static final float MINIMUM_SCORE = 0.3f;

  static final List<String> WORDS = loadWords();

  private static List<String> loadWords() {
    String language = PRIMARY_LANGUAGE;
    try (InputStream stream = resource(language)) {
      if (stream == null) {
        language = FALLBACK_LANGUAGE;
        try (InputStream fallback = resource(language)) {
          if (fallback == null) {
            throw new IllegalStateException("No se encontró un diccionario de moderación");
          }
          return readWords(language, fallback);
        }
      }
      return readWords(language, stream);
    } catch (IOException exception) {
      throw new UncheckedIOException("No se pudo leer el diccionario de moderación", exception);
    }
  }

  private static InputStream resource(String language) {
    return LibraryBlockedWords.class.getResourceAsStream(DICTIONARY_RESOURCE_PREFIX + language);
  }

  private static List<String> readWords(String language, InputStream stream) throws IOException {
    Dictionary dictionary = Dictionary.read(language, stream);
    return java.util.stream.StreamSupport.stream(dictionary.spliterator(), false)
        .filter(profanity -> profanity.score() >= MINIMUM_SCORE)
        .filter(profanity -> profanity.text().matches("\\p{L}+"))
        .map(Profanity::text)
        .map(ServerBlockedWord::normalize)
        .distinct()
        .sorted()
        .toList();
  }

  private LibraryBlockedWords() {}
}
