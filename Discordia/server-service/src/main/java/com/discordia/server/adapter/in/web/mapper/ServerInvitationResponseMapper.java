package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.invitation.ActiveServerInvitationResponse;
import com.discordia.server.adapter.in.web.dto.invitation.ServerInvitationResponse;
import com.discordia.server.application.result.invitation.GeneratedServerInvitation;
import com.discordia.server.domain.model.ServerInvitation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Traduce una invitación recién emitida al DTO de la API, incluyendo su token en claro. */
@Mapper(componentModel = "spring")
public interface ServerInvitationResponseMapper {
  @Mapping(target = "serverId", source = "invitation.serverId")
  @Mapping(target = "createdBy", source = "invitation.createdBy")
  @Mapping(target = "createdAt", source = "invitation.createdAt")
  @Mapping(target = "expiresAt", source = "invitation.expiresAt")
  @Mapping(target = "maxUses", source = "invitation.maxUses")
  ServerInvitationResponse toResponse(GeneratedServerInvitation generated);

  ActiveServerInvitationResponse toActiveResponse(ServerInvitation invitation);
}
