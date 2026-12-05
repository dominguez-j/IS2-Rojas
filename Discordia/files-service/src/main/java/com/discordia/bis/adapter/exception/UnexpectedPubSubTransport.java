package com.discordia.bis.adapter.exception;

public final class UnexpectedPubSubTransport extends IllegalStateException {
  public UnexpectedPubSubTransport() {
    super("Pub/Sub requires the audited OkHttp transport");
  }
}
