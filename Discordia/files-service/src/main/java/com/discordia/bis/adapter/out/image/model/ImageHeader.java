package com.discordia.bis.adapter.out.image.model;

import com.discordia.bis.domain.model.valueObject.ImageDimensions;
import com.discordia.bis.domain.model.valueObject.ImageFormat;
import java.util.Objects;

/** Datos de la primera imagen obtenidos sin solicitar un raster completo. */
public record ImageHeader(ImageFormat format, ImageDimensions dimensions) {
  public ImageHeader {
    Objects.requireNonNull(format);
    Objects.requireNonNull(dimensions);
  }
}
