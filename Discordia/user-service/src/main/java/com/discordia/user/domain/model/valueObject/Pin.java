package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.exception.InvalidPinException;
import java.util.regex.Pattern;

public record Pin(String value) {
  public static final int MIN_LENGTH = 6;
  public static final int MAX_LENGTH = 12;
  private static final Pattern DIGITS = Pattern.compile("^\\d+$");

  public Pin {
    if (value == null
        || value.length() < MIN_LENGTH
        || value.length() > MAX_LENGTH
        || !DIGITS.matcher(value).matches()) {
      throw new InvalidPinException(
          "PIN must have between " + MIN_LENGTH + " and " + MAX_LENGTH + " digits");
    }
  }

  // El PIN es una credencial: no se expone en logs ni mensajes de error.
  @Override
  public String toString() {
    return "Pin[******]";
  }
}
