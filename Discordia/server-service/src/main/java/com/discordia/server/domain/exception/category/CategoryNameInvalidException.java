package com.discordia.server.domain.exception.category;

public class CategoryNameInvalidException extends RuntimeException {
  public CategoryNameInvalidException(String message) {
    super(message);
  }
}
