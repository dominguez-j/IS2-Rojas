package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.ThumbnailJob;

/** Traduce el resultado terminal al contrato, sin publicar ni decidir estado. */
public interface ThumbnailEventEncoder {
  /**
   * @param job resultado AVAILABLE o FAILED @return JSON sin URLs; falla ante estado no publicable
   */
  String encode(ThumbnailJob job);
}
