package com.discordia.server.application.usecase.server;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class LibraryBlockedWordsTest {

  @Test
  void shouldLoadUniqueWordsFromTheSpanishLibraryDictionary() {
    assertFalse(LibraryBlockedWords.WORDS.isEmpty());
    assertTrue(LibraryBlockedWords.WORDS.size() >= 10);
    assertTrue(LibraryBlockedWords.WORDS.stream().allMatch(word -> word.matches("\\p{L}+")));
    assertTrue(LibraryBlockedWords.WORDS.size() == new HashSet<>(LibraryBlockedWords.WORDS).size());
  }
}
