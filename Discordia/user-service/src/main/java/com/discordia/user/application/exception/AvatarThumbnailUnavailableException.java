package com.discordia.user.application.exception;

public final class AvatarThumbnailUnavailableException extends RuntimeException {
  public AvatarThumbnailUnavailableException(Throwable cause) {
    super("Avatar thumbnail signing is temporarily unavailable", cause);
  }
}
