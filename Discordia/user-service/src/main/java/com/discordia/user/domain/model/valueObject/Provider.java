package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import java.util.Locale;
import java.util.regex.Pattern;

public record Provider(String value) {
  private static final Pattern PATTERN = Pattern.compile("[a-z0-9_-]{2,32}");

  public static final Provider GOOGLE = new Provider("google");

  public Provider {
    if (value == null || value.isBlank()) {
      throw new InvalidFederatedIdentityException("provider must not be blank");
    }
    value = value.strip().toLowerCase(Locale.ROOT);
    if (!PATTERN.matcher(value).matches()) {
      throw new InvalidFederatedIdentityException("invalid provider: " + value);
    }
  }
}
