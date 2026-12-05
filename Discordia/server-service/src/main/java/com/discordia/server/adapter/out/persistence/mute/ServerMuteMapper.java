package com.discordia.server.adapter.out.persistence.mute;

import com.discordia.server.domain.model.ServerMute;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Traduce entre el modelo de dominio y la entidad JPA de silencios de un servidor. */
@Mapper(componentModel = "spring")
public interface ServerMuteMapper {

  @Mapping(target = "id.serverId", source = "serverId")
  @Mapping(target = "id.username", source = "username")
  ServerMuteEntity toEntity(ServerMute domain);

  @Mapping(target = "serverId", source = "id.serverId")
  @Mapping(target = "username", source = "id.username")
  ServerMute toDomain(ServerMuteEntity entity);
}
