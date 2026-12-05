package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidThumbnail;

/** Parámetros inmutables de admisión; cambios operativos no alteran tareas ya admitidas. */
public record ThumbnailRecipe(int maxDimension, int quality, int maxBytes) {
  public ThumbnailRecipe {
    if (maxDimension < 1
        || maxDimension > 256
        || quality < 1
        || quality > 100
        || maxBytes < 1
        || maxBytes > 300_000) throw new InvalidThumbnail();
  }

  public String identity() {
    return "webp-static-v1-" + maxDimension + "-" + quality + "-" + maxBytes;
  }
}
