package com.discordia.bis.adapter.out.image.validator;

import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.domain.policy.Validator;
import lombok.RequiredArgsConstructor;

/**
 * Exige que el formato reconocido por la firma pertenezca al tipo de carga: un GIF real es válido
 * para un emoji, pero un avatar lo rechaza igual que a un formato desconocido.
 */
@RequiredArgsConstructor
public final class ImageKindFormatValidator implements Validator<ImageInspection> {
  private final UploadKind kind;

  @Override
  public void validate(ImageInspection input) {
    if (!kind.accepts(input.policy().format())) {
      throw new ImageInspectionRejected("INVALID_IMAGE_FORMAT");
    }
  }
}
