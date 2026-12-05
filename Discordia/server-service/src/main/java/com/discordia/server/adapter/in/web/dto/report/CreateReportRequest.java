package com.discordia.server.adapter.in.web.dto.report;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

@Schema(
    name = "CreateReportRequest",
    description = "Reporte de un mensaje o un usuario del servidor de la ruta.")
public record CreateReportRequest(
    @Schema(
            description = "Tipo de contenido reportado",
            example = "message",
            allowableValues = {"message", "user"})
        @NotBlank(message = "targetType is required")
        @Pattern(regexp = "message|user", message = "targetType must be 'message' or 'user'")
        String targetType,
    @Schema(
            description =
                "Id del mensaje (si targetType es message) o username del usuario (si es user)",
            example = "msg_01J")
        @NotBlank(message = "targetRef is required")
        @Size(max = 255, message = "targetRef cannot exceed 255 characters")
        String targetRef,
    @Schema(description = "Canal del mensaje reportado; requerido para reportes de mensaje")
        UUID channelId,
    @Schema(description = "Motivo del reporte", example = "Spam repetido")
        @NotBlank(message = "reason is required")
        @Size(max = 512, message = "reason cannot exceed 512 characters")
        String reason,
    @Schema(
            description =
                "Extracto y autor del mensaje reportado, para que el moderador lo vea sin otra"
                    + " llamada; se ignora para reportes de usuario",
            example = "mateo: compra seguidores aca")
        @Size(max = 280, message = "context cannot exceed 280 characters")
        String context) {}
