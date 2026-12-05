package com.discordia.bis.domain.policy.image;

import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.model.valueObject.ImageDimensions;
import com.discordia.bis.domain.policy.Validator;
import lombok.RequiredArgsConstructor;

/** Máximo inclusivo por dirección, proveniente de configuración validada. */
@RequiredArgsConstructor
public final class DimensionLimitValidator implements Validator<ImageDimensions> {
  private final int maximumDimension;

  @Override
  public void validate(ImageDimensions input) {
    if (input.width() > maximumDimension || input.height() > maximumDimension) {
      throw new ImageInspectionRejected("DIMENSIONS_OUT_OF_RANGE");
    }
  }
}
