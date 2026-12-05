package com.discordia.user.adapter.in.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AvatarUploadRequest(
    @NotBlank @Pattern(regexp = "image/(png|jpeg|webp)") String contentType,
    @jakarta.validation.Valid AvatarCropRequest crop) {
  public AvatarUploadRequest(String contentType) {
    this(contentType, null);
  }
}
