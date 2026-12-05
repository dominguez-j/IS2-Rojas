package com.discordia.server.adapter.out.persistence.emoji;

import com.discordia.server.domain.model.ServerEmoji;
import org.mapstruct.Mapper;

/** Traduce entre el modelo de dominio y la entidad JPA de emojis del servidor. */
@Mapper(componentModel = "spring")
public interface ServerEmojiMapper {
  ServerEmojiEntity toEntity(ServerEmoji domain);

  ServerEmoji toDomain(ServerEmojiEntity entity);
}
