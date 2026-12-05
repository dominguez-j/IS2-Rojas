package com.discordia.bis.application.usecase.messageUpload.reserve;

import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.MessageUploadDestination;
import java.util.UUID;

/** Creates or recovers the durable portion of a message upload preparation. */
public interface ReserveMessageUploadUseCase {
  /**
   * Commits one attempt per actor/key. Invoke outside other transactions before signing a URL.
   *
   * @param actorId canonical authenticated username supplied by Messaging Service
   * @param idempotencyKey stable key for retries of this preparation
   * @param destination authorized channel or conversation
   * @param filename nonblank display name, separate from the object key
   * @return committed reservation with its original expiration
   * @throws IllegalArgumentException if the actor or filename is blank
   * @throws com.discordia.bis.application.exception.MessageConflict if replay changes details
   * @throws com.discordia.bis.application.exception.ExpiredMessageUploadReservation if expired
   * @throws com.discordia.bis.application.exception.PersistenceFailure on durable storage failure
   */
  MessageUploadReservation reserve(
      String actorId, UUID idempotencyKey, MessageUploadDestination destination, String filename);
}
