package com.discordia.server.application.service;

/** Delay from a dispatch to the next attempt or to the final confirmation deadline. */
public final class PushPermissionRetry {
  public static final int MAX_ATTEMPTS = 8;

  public static final int INCREMENT_MINUTES = 15;
  public static final int MAX_DELAY_MINUTES = 60;

  public static int delayMinutes(int attempt) {
    return Math.min(attempt * INCREMENT_MINUTES, MAX_DELAY_MINUTES);
  }

  private PushPermissionRetry() {}
}
