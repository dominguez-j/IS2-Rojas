package com.discordia.bis.adapter.out.image.validator;

import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.policy.Validator;

/** Aplica la política estructural del formato identificado; no decodifica píxeles. */
public final class ImageStructureValidator implements Validator<ImageInspection> {
  @Override
  public void validate(ImageInspection input) {
    if (!input.policy().isValid(input.bytes())) {
      throw new ImageInspectionRejected("INVALID_IMAGE_FORMAT");
    }
  }
}
