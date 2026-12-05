package com.discordia.bis.application.result;

/** Durable outcome of evaluating a finalization against an attachment reservation. */
public enum MessageUploadConfirmationResult {
  CONFIRMED,
  DUPLICATE,
  CONFLICT,
  CLOSED,
  UNRESERVED
}
