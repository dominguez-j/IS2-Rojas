package com.discordia.server.adapter.in.web.dto.member;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(name = "ServerBanResponse", description = "Ban vigente de un usuario en un servidor.")
public record ServerBanResponse(
    @Schema(description = "Id del servidor") UUID serverId,
    @Schema(description = "Username del usuario baneado") String username,
    @Schema(description = "Username de quien aplicó el ban") String bannedBy,
    @Schema(description = "Fecha en que se aplicó el ban (RFC 3339 UTC)") Instant bannedAt,
    @Schema(description = "Motivo del ban") String reason) {

  public ServerBanResponse(UUID serverId, String username, String bannedBy, Instant bannedAt) {
    this(serverId, username, bannedBy, bannedAt, null);
  }
}
