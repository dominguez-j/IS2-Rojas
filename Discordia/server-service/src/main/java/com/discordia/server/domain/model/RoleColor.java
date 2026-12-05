package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.role.RoleColorInvalidException;
import java.util.Locale;

/** Color hexadecimal de un rol, en la forma {@code #RRGGBB}. */
public record RoleColor(String value) {

  private static final String PATTERN = "^#[0-9a-fA-F]{6}$";

  public RoleColor {
    if (value == null) {
      throw new RoleColorInvalidException("Role color must be a hex value such as #5B6EF5");
    }
    value = value.strip();
    if (!value.matches(PATTERN)) {
      throw new RoleColorInvalidException(
          "Role color must be a hex value of 6 digits such as #5B6EF5");
    }
    value = value.toUpperCase(Locale.ROOT);
  }
}
