package com.discordia.bis.adapter.out.image.validator;

import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.domain.policy.Validator;
import lombok.RequiredArgsConstructor;

/** Rechaza tamaños de archivo fuera de la política antes de interpretar contenido. */
@RequiredArgsConstructor
public final class ImageSizeValidator implements Validator<ImageInspection> {
  private final UploadKind kind;

  @Override
  public void validate(ImageInspection input) {
    if (!kind.acceptsSize(input.source().size())) {
      throw new ImageInspectionRejected("SIZE_OUT_OF_RANGE");
    }
  }
}
