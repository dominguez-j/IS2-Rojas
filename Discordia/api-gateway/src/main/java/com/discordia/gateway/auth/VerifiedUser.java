package com.discordia.gateway.auth;

import java.util.Locale;

public record VerifiedUser(String username, PlatformRole role) {

  public VerifiedUser(String username) {
    this(username, PlatformRole.USER);
  }

  public VerifiedUser {
    if (username == null || username.isBlank() || username.indexOf('\0') >= 0) {
      throw new IllegalArgumentException("Invalid username");
    }
    username = username.strip().toLowerCase(Locale.ROOT);
    if (username.length() < 3 || username.length() > 22) {
      throw new IllegalArgumentException("Invalid username");
    }
    if (role == null) {
      throw new IllegalArgumentException("Invalid platform role");
    }
  }
}
