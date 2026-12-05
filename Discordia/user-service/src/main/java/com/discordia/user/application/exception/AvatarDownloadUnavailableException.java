package com.discordia.user.application.exception;

public final class AvatarDownloadUnavailableException extends RuntimeException {
  public AvatarDownloadUnavailableException(Throwable cause) {
    super("Avatar download signing is temporarily unavailable", cause);
  }
}
