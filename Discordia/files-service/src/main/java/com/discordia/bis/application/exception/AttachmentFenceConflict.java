package com.discordia.bis.application.exception;

public final class AttachmentFenceConflict extends IllegalStateException {
  public AttachmentFenceConflict() {
    super("Attachment generation ownership or the live cleanup claim could not be established");
  }
}
