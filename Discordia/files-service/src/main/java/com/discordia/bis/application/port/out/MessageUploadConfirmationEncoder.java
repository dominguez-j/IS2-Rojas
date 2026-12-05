package com.discordia.bis.application.port.out;

import java.time.Instant;
import java.util.UUID;

/** Serializes the public message that confirms an attachment generation. */
public interface MessageUploadConfirmationEncoder {
  /**
   * @param uploadId reservation identity, also used as the event identity
   * @param generation exact positive GCS generation
   * @param confirmedAt time of confirmation in UTC at microsecond precision
   * @return publication payload without performing I/O
   */
  String encode(UUID uploadId, long generation, Instant confirmedAt);

  /**
   * @param uploadId identity of a durably closed reservation
   * @return JSON replay closure payload, without performing I/O
   */
  String encodeClosed(UUID uploadId);
}
