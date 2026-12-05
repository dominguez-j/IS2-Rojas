package com.discordia.user.domain.exception;

public final class InvalidAvatarColorException extends IllegalArgumentException {
  public InvalidAvatarColorException() {
    super("Avatar fallback color must use #RRGGBB");
  }
}
