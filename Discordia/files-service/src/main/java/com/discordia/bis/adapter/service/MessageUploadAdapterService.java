package com.discordia.bis.adapter.service;

import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import com.discordia.bis.application.result.MessageUploadConfirmationResult;
import java.util.UUID;

/** Bridges attachment notifications to the durable upload confirmation flow. */
public interface MessageUploadAdapterService {
  /**
   * Evaluates a trusted GCS notification and returns after the database transaction ends.
   *
   * @param event non-null object metadata
   * @return committed confirmation or the reason no state changed
   * @throws com.discordia.bis.application.exception.PersistenceFailure on a database failure
   */
  MessageUploadConfirmationResult confirm(MessageUploadFinalization event);

  /**
   * Recovers the result of a previous attachment confirmation.
   *
   * @param uploadId trusted message upload identity
   * @throws RuntimeException if the replay cannot be recorded or a terminal reply is unconfirmed
   */
  void replay(UUID uploadId);
}
