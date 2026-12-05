package com.discordia.user.adapter.in.web.dto;

import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.UserProfileStateSource;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(
    name = "UpdateUserProfileRequest",
    description = "Campos mutables de un perfil. Todos son opcionales y se aplican parcialmente.")
public record UpdateUserProfileRequest(
    @Schema(description = "Alias público repetible", example = "New Alias")
        @Size(min = 3, max = 22)
        @Pattern(regexp = "^[^\\u0000]*$", message = "Alias contains unsupported characters")
        String alias,
    @Schema(description = "Descripción pública del perfil", example = "Nueva descripción")
        @Size(max = 2000)
        @Pattern(regexp = "^[^\\u0000]*$", message = "Description contains unsupported characters")
        String description,
    @Schema(description = "Estado visible del perfil", example = "IDLE") UserProfileState state,
    @Schema(
            description = "Texto de estado personalizado (máx 64 caracteres)",
            example = "Playing chess")
        @Size(max = 64)
        String statusText,
    @jakarta.validation.Valid AvatarCropUpdateRequest avatarCrop,
    @Schema(
            description =
                "Origen del cambio de estado. INACTIVITY marca el ausente automático (IDLE) y la"
                    + " vuelta a ONLINE por actividad: nunca pisa una elección manual. Si se omite,"
                    + " el cambio es MANUAL. Requiere state.",
            example = "INACTIVITY")
        UserProfileStateSource stateSource) {
  public UpdateUserProfileRequest(
      String alias, String description, UserProfileState state, String statusText) {
    this(alias, description, state, statusText, null, null);
  }

  public UpdateUserProfileRequest(
      String alias,
      String description,
      UserProfileState state,
      String statusText,
      AvatarCropUpdateRequest avatarCrop) {
    this(alias, description, state, statusText, avatarCrop, null);
  }
}
