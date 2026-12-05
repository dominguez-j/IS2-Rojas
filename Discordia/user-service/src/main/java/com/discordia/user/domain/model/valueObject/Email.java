package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.exception.EmptyEmailException;
import com.discordia.user.domain.exception.InvalidEmailException;
import com.discordia.user.domain.exception.InvalidTextInputException;
import java.util.Locale;
import java.util.regex.Pattern;

public record Email(String value) {
  public static final int MAX_LENGTH = 40;
  private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

  public Email {
    if (value == null || value.isBlank()) {
      throw new EmptyEmailException();
    }
    if (value.indexOf('\0') >= 0) {
      throw new InvalidTextInputException("Email");
    }
    value = value.strip().toLowerCase(Locale.ROOT);
    if (value.length() > MAX_LENGTH || !EMAIL_PATTERN.matcher(value).matches()) {
      throw new InvalidEmailException();
    }
  }
}
