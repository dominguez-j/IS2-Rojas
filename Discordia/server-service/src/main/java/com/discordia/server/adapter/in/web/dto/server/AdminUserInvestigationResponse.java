package com.discordia.server.adapter.in.web.dto.server;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Membresías, reportes y resoluciones asociadas a un usuario.")
public record AdminUserInvestigationResponse(
    String username,
    List<AdminUserServerMembershipResponse> servers,
    List<AdminInvestigationReportResponse> reports) {}
