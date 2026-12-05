package com.discordia.user.domain.exception;

public final class InvalidAvatarContentTypeException extends RuntimeException {
  public InvalidAvatarContentTypeException() {
    super("Avatar content type must be image/png, image/jpeg or image/webp");
  }
}
