package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.member.ServerBanResponse;
import com.discordia.server.domain.model.ServerBan;
import org.mapstruct.Mapper;

/** Traduce el modelo de dominio de bans a los DTO de la API. */
@Mapper(componentModel = "spring")
public interface ServerBanResponseMapper {
  ServerBanResponse toResponse(ServerBan ban);
}
