package com.discordia.bis.adapter.out.image.validator;

import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.domain.policy.Validator;
import com.discordia.bis.domain.policy.image.PixelCountValidator;
import lombok.RequiredArgsConstructor;

/** Aplica el máximo total de píxeles sin asignar memoria para un raster. */
@RequiredArgsConstructor
public final class ImagePixelCountValidator implements Validator<ImageInspection> {
  private final PixelCountValidator rule;

  @Override
  public void validate(ImageInspection input) {
    input.header().dimensions().apply(rule);
  }
}
