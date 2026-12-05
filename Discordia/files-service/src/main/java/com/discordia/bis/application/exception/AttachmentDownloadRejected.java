package com.discordia.bis.application.exception;

import lombok.Getter;

/** Safe failure returned during authorization or signing. */
@Getter
public final class AttachmentDownloadRejected extends RuntimeException {
  public enum Reason {
    NOT_FOUND,
    FORBIDDEN,
    UPLOAD_PENDING,
    DOWNLOAD_UNAVAILABLE
  }

  private final Reason reason;

  public AttachmentDownloadRejected(Reason reason) {
    super(reason.name());
    this.reason = reason;
  }
}
