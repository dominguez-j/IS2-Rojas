package com.discordia.server.domain.exception.report;

public class ReportNotFoundException extends RuntimeException {
  public ReportNotFoundException(String message) {
    super(message);
  }
}
