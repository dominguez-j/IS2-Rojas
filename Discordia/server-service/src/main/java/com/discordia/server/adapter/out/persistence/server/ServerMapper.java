package com.discordia.server.adapter.out.persistence.server;

import com.discordia.server.domain.model.Server;
import org.mapstruct.Mapper;

/** Traduce entre el modelo de dominio y la entidad JPA de servidores. */
@Mapper(componentModel = "spring")
public interface ServerMapper {
  ServerEntity toEntity(Server domain);

  Server toDomain(ServerEntity entity);
}
