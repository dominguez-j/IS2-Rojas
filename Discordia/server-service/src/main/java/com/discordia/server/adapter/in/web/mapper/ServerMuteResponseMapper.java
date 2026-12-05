package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.member.ServerMuteResponse;
import com.discordia.server.domain.model.ServerMute;
import org.mapstruct.Mapper;

/** Traduce el modelo de dominio de silencios a los DTO de la API. */
@Mapper(componentModel = "spring")
public interface ServerMuteResponseMapper {
  ServerMuteResponse toResponse(ServerMute mute);
}
