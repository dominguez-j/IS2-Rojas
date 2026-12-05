package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.exception.EmptyUsernameException;
import com.discordia.user.domain.exception.InvalidTextInputException;
import com.discordia.user.domain.exception.InvalidUsernameException;
import java.util.Locale;

public record Username(String value) {
  public static final int MIN_LENGTH = 3;
  public static final int MAX_LENGTH = 22;

  public Username {
    if (value == null || value.isBlank()) {
      throw new EmptyUsernameException();
    }
    if (value.indexOf('\0') >= 0) {
      throw new InvalidTextInputException("Username");
    }
    value = value.strip().toLowerCase(Locale.ROOT);
    int length = value.codePointCount(0, value.length());
    if (length < MIN_LENGTH || length > MAX_LENGTH) {
      throw new InvalidUsernameException(value);
    }
  }
}
