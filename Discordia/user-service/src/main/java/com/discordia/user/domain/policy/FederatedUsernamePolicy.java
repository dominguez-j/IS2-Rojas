package com.discordia.user.domain.policy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class FederatedUsernamePolicy {
  private static final int MIN_LENGTH = 3;
  private static final int MAX_LENGTH = 22;
  private static final String FALLBACK_BASE = "user";
  private static final int DEFAULT_CANDIDATES = 20;

  private FederatedUsernamePolicy() {}

  public static List<String> candidates(String email) {
    return candidates(email, DEFAULT_CANDIDATES);
  }

  public static List<String> candidates(String email, int amount) {
    String base = sanitize(localPart(email));
    if (base.length() < MIN_LENGTH) {
      base = FALLBACK_BASE + base;
    }
    base = base.substring(0, Math.min(base.length(), MAX_LENGTH));

    List<String> result = new ArrayList<>();
    result.add(base);
    for (int i = 1; i < amount; i++) {
      String suffix = "-" + i;
      int prefixLength = Math.min(base.length(), MAX_LENGTH - suffix.length());
      result.add(base.substring(0, prefixLength) + suffix);
    }
    result.add("user-" + UUID.randomUUID().toString().substring(0, 8));
    return result;
  }

  private static String localPart(String email) {
    if (email == null) {
      return "";
    }
    int at = email.indexOf('@');
    return at > 0 ? email.substring(0, at) : email;
  }

  private static String sanitize(String value) {
    return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "");
  }
}
