package com.discordia.server.adapter.out.persistence.emoji;

import com.discordia.server.domain.model.EmojiFileDeletion;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface EmojiFileDeletionMapper {
  EmojiFileDeletionEntity toEntity(EmojiFileDeletion domain);

  EmojiFileDeletion toDomain(EmojiFileDeletionEntity entity);
}
