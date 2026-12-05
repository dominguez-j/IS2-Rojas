package com.discordia.server.adapter.out.persistence.member;

import com.discordia.server.domain.model.ServerMember;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Traduce entre el modelo de dominio y la entidad JPA de membresías. */
@Mapper(componentModel = "spring")
public interface ServerMemberMapper {

  @Mapping(target = "serverId", source = "id.serverId")
  @Mapping(target = "username", source = "id.username")
  ServerMember toDomain(ServerMemberEntity entity);

  @Mapping(target = "id.serverId", source = "serverId")
  @Mapping(target = "id.username", source = "username")
  ServerMemberEntity toEntity(ServerMember member);
}
