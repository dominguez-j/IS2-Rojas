package com.discordia.server.adapter.out.persistence.icon;

import com.discordia.server.domain.model.ServerIconFileDeletion;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ServerIconFileDeletionMapper {
  ServerIconFileDeletionEntity toEntity(ServerIconFileDeletion domain);

  ServerIconFileDeletion toDomain(ServerIconFileDeletionEntity entity);
}
