package com.discordia.bis.adapter.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidPromotion extends IllegalArgumentException {
  public InvalidPromotion() {
    super("Promotion requires approval and allowed buckets");
  }

  public InvalidPromotion(Throwable cause) {
    super("Promotion requires approval and allowed buckets", cause);
  }
}
