package com.discordia.server.adapter.out.persistence.blockedword;

import com.discordia.server.domain.model.ServerBlockedWord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Traduce entre el modelo de dominio y la entidad JPA de palabras prohibidas. */
@Mapper(componentModel = "spring")
public interface BlockedWordMapper {

  @Mapping(target = "id.serverId", source = "serverId")
  @Mapping(target = "id.word", source = "word")
  BlockedWordEntity toEntity(ServerBlockedWord domain);

  @Mapping(target = "serverId", source = "id.serverId")
  @Mapping(target = "word", source = "id.word")
  ServerBlockedWord toDomain(BlockedWordEntity entity);
}
