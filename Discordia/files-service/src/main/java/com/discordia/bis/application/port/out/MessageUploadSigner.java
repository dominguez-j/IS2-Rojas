package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.result.MessageUploadGrant;

/** Issues an upload grant for the object from a committed reservation. */
public interface MessageUploadSigner {
  /**
   * @param reservation committed attempt whose original deadline bounds the signature
   * @return signed URL and required request headers
   * @throws com.discordia.bis.application.exception.ExpiredMessageUploadReservation if expired
   * @throws com.discordia.bis.application.exception.MessageUploadSigningFailure on signing failure
   */
  MessageUploadGrant sign(MessageUploadReservation reservation);
}
