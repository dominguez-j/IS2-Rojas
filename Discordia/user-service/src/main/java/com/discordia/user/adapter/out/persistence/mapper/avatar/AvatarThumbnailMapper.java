package com.discordia.user.adapter.out.persistence.mapper.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarThumbnailEntity;
import com.discordia.user.domain.model.AvatarThumbnail;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.AvatarThumbnailStatus;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Traduce el resultado terminal de miniatura sin alterar sus invariantes. */
@Mapper(componentModel = "spring")
public interface AvatarThumbnailMapper {
  @Mapping(target = "status", expression = "java(thumbnail.status().name())")
  @Mapping(target = "thumbnailBucket", source = "output.bucket")
  @Mapping(target = "thumbnailObject", source = "output.name")
  @Mapping(target = "thumbnailGeneration", source = "output.generation")
  @Mapping(
      target = "contentType",
      expression = "java(thumbnail.contentType() == null ? null : thumbnail.contentType().value())")
  AvatarThumbnailEntity toEntity(AvatarThumbnail thumbnail);

  default AvatarThumbnail toDomain(AvatarThumbnailEntity entity) {
    AvatarObject output =
        entity.getThumbnailBucket() == null
            ? null
            : new AvatarObject(
                entity.getThumbnailBucket(),
                entity.getThumbnailObject(),
                entity.getThumbnailGeneration());
    return new AvatarThumbnail(
        entity.getUploadId(),
        AvatarThumbnailStatus.valueOf(entity.getStatus()),
        output,
        entity.getContentType() == null ? null : new AvatarContentType(entity.getContentType()),
        entity.getSizeBytes(),
        entity.getWidth(),
        entity.getHeight(),
        entity.getFailureReason(),
        entity.getCompletedAt(),
        entity.getInvalidatedAt());
  }
}
