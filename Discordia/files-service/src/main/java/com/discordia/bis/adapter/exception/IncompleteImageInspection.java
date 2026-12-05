package com.discordia.bis.adapter.exception;

/** La composición intentó consumir datos que todavía no fueron inspeccionados. */
public final class IncompleteImageInspection extends IllegalStateException {
  public IncompleteImageInspection() {
    super("Required image inspection facts are unavailable");
  }
}
