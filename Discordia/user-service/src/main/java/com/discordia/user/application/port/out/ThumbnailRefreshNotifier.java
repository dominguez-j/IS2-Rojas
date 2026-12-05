package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.valueObject.Username;
import java.util.UUID;

/** Schedules an optional real-time notice after the current transaction commits. */
public interface ThumbnailRefreshNotifier {
  void notifyAfterCommit(Username owner, UUID uploadId);
}
