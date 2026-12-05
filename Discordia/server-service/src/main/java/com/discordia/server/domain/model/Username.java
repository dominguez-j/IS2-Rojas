package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.InvalidUsernameException;
import java.util.Locale;

/** A reference to the canonical account identity owned by users-service. */
public record Username(String value) {
  public Username {
    if (value == null || value.isBlank() || value.indexOf('\0') >= 0) {
      throw new InvalidUsernameException("Invalid username");
    }
    value = value.strip().toLowerCase(Locale.ROOT);
    if (value.length() < 3 || value.length() > 22) {
      throw new InvalidUsernameException("Invalid username length");
    }
  }
}
