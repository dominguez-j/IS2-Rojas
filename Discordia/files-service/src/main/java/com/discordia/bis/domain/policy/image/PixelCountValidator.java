package com.discordia.bis.domain.policy.image;

import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.model.valueObject.ImageDimensions;
import com.discordia.bis.domain.policy.Validator;
import lombok.RequiredArgsConstructor;

/** Máximo inclusivo de píxeles, proveniente de configuración validada. */
@RequiredArgsConstructor
public final class PixelCountValidator implements Validator<ImageDimensions> {
  private final long maximumPixels;

  @Override
  public void validate(ImageDimensions input) {
    if (input.pixelCount() > maximumPixels) {
      throw new ImageInspectionRejected("PIXEL_COUNT_OUT_OF_RANGE");
    }
  }
}
