package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.member.ServerMemberResponse;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;
import org.mapstruct.Mapper;

/** Traduce el modelo de dominio de membresías a los DTO de la API. */
@Mapper(componentModel = "spring")
public interface ServerMemberResponseMapper {
  ServerMemberResponse toResponse(ServerMember member, List<String> roles);
}
