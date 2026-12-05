package com.discordia.server.adapter.out.persistence.ban;

import com.discordia.server.domain.model.ServerBan;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Traduce entre el modelo de dominio y la entidad JPA de bans de un servidor. */
@Mapper(componentModel = "spring")
public interface ServerBanMapper {

  @Mapping(target = "id.serverId", source = "serverId")
  @Mapping(target = "id.username", source = "username")
  ServerBanEntity toEntity(ServerBan domain);

  @Mapping(target = "serverId", source = "id.serverId")
  @Mapping(target = "username", source = "id.username")
  ServerBan toDomain(ServerBanEntity entity);
}
