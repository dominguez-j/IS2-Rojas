package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.exception.EmptyCreationDateException;
import java.time.Instant;

public record CreationDate(Instant value) {
  public CreationDate {
    if (value == null) {
      throw new EmptyCreationDateException();
    }
  }
}
