package com.discordia.bis.domain.model.valueObject;

import com.discordia.bis.domain.exception.InvalidImageDimensions;
import com.discordia.bis.domain.policy.Validator;
import java.util.Objects;

/** Dimensiones positivas de cabeceras, sin asignar memoria para píxeles. */
public record ImageDimensions(int width, int height) {
  public ImageDimensions {
    if (width < 1 || height < 1) throw new InvalidImageDimensions();
  }

  public long pixelCount() {
    return (long) width * height;
  }

  public ImageDimensions apply(Validator<ImageDimensions> validator) {
    Objects.requireNonNull(validator).validate(this);
    return this;
  }
}
