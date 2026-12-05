package com.discordia.server.adapter.in.web.dto.icon;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(
    name = "ServerIconUploadStatusResponse",
    description =
        "Estado de un intento de carga. PENDING mientras se valida; APPROVED es el ícono vigente;"
            + " REJECTED trae el motivo; EXPIRED, CANCELLED y DISCARDED ya no se muestran.")
public record ServerIconUploadStatusResponse(
    UUID uploadId,
    @Schema(
            allowableValues = {
              "PENDING",
              "APPROVED",
              "REJECTED",
              "EXPIRED",
              "CANCELLED",
              "DISCARDED"
            })
        String status,
    @Schema(description = "Es el ícono que se muestra") boolean current,
    @Schema(allowableValues = {"PENDING", "AVAILABLE", "FAILED"}) String thumbnailState,
    @Schema(description = "Motivo del rechazo", nullable = true) String rejectionReason) {}
