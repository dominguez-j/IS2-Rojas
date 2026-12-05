package com.discordia.bis.application.port.out;

import java.util.UUID;

/** Requests local capacity to dispatch a committed attachment cleanup intent. */
public interface AttachmentCleanupDispatch {
  /**
   * Submits a best-effort wake-up outside the reservation transaction. The durable intent remains
   * recoverable if local capacity is unavailable.
   *
   * @param uploadId committed reservation identity
   */
  void wake(UUID uploadId);
}
