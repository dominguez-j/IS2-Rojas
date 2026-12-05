package com.discordia.bis.application.command.outbox.claimPublicationTasks;

import com.discordia.bis.application.exception.InvalidTaskParameters;
import java.time.Duration;

public record ClaimPublicationTasks(int capacity, String owner, Duration lease) {
  public ClaimPublicationTasks {
    if (capacity < 1 || owner == null || owner.isBlank() || lease == null || lease.toMillis() < 1)
      throw new InvalidTaskParameters();
  }
}
