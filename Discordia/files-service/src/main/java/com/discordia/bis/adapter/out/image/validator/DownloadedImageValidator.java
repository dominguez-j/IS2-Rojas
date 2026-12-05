package com.discordia.bis.adapter.out.image.validator;

import com.discordia.bis.adapter.exception.IncompleteImageDownload;
import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.domain.policy.Validator;

/** Una descarga inconsistente es una falla técnica, no un rechazo de contenido. */
public final class DownloadedImageValidator implements Validator<ImageInspection> {
  @Override
  public void validate(ImageInspection input) {
    if (input.bytes().remaining() != input.source().size()) throw new IncompleteImageDownload();
  }
}
