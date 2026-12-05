package com.discordia.bis.adapter.out.image.validator;

import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.domain.policy.Validator;
import com.discordia.bis.domain.policy.image.DimensionLimitValidator;
import lombok.RequiredArgsConstructor;

/** Aplica el máximo por dirección a las dimensiones ya inspeccionadas. */
@RequiredArgsConstructor
public final class ImageDimensionValidator implements Validator<ImageInspection> {
  private final DimensionLimitValidator rule;

  @Override
  public void validate(ImageInspection input) {
    input.header().dimensions().apply(rule);
  }
}
