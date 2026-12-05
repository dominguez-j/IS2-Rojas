package com.discordia.server.domain.exception.report;

/** El reporte no puede resolverse porque Messaging no confirmó el borrado solicitado. */
public class MessageDeletionFailedException extends RuntimeException {

  public MessageDeletionFailedException(String message) {
    super(message);
  }
}
