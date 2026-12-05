package com.discordia.user.adapter.out.persistence.mapper.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarSettingsEntity;
import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.valueObject.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface AvatarSettingsMapper {
  @Mapping(target = "username", source = "owner.value")
  @Mapping(target = "fallbackColor", source = "fallbackColor.value")
  AvatarSettingsEntity toEntity(AvatarSettings settings);

  default AvatarSettings toDomain(AvatarSettingsEntity entity) {
    return new AvatarSettings(
        new Username(entity.getUsername()),
        entity.getFallbackColor() == null ? null : new AvatarColor(entity.getFallbackColor()),
        entity.getRemovedThroughSequence());
  }
}
