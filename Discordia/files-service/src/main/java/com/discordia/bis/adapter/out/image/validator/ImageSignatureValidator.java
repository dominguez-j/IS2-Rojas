package com.discordia.bis.adapter.out.image.validator;

import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.policy.Validator;
import com.discordia.bis.domain.policy.factory.ImageFormatPolicyFactory;
import lombok.RequiredArgsConstructor;

/** Identifica el formato por firma y conserva la política elegida en el contexto. */
@RequiredArgsConstructor
public final class ImageSignatureValidator implements Validator<ImageInspection> {
  private final ImageFormatPolicyFactory policies;

  @Override
  public void validate(ImageInspection input) {
    input.recordPolicy(
        policies
            .create(input.bytes())
            .orElseThrow(() -> new ImageInspectionRejected("INVALID_IMAGE_FORMAT")));
  }
}
