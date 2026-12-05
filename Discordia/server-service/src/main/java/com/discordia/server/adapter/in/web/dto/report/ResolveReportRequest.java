package com.discordia.server.adapter.in.web.dto.report;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(name = "ResolveReportRequest", description = "Nuevo estado de un reporte en revisión.")
public record ResolveReportRequest(
    @Schema(
            description = "Estado al que se mueve el reporte",
            example = "resolved",
            allowableValues = {"resolved", "dismissed"})
        @NotBlank(message = "status is required")
        @Pattern(
            regexp = "resolved|dismissed",
            message = "status must be 'resolved' or 'dismissed'")
        String status) {}
