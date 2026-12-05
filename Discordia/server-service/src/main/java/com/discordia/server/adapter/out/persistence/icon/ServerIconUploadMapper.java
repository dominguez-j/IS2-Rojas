package com.discordia.server.adapter.out.persistence.icon;

import com.discordia.server.domain.model.IconCrop;
import com.discordia.server.domain.model.ServerIconUpload;
import org.springframework.stereotype.Component;

/** Traduce entre el intento de ícono y su entidad; el recorte se guarda en columnas planas. */
@Component
public class ServerIconUploadMapper {

  public ServerIconUploadEntity toEntity(ServerIconUpload domain) {
    IconCrop crop = domain.crop();
    return new ServerIconUploadEntity(
        domain.uploadId(),
        domain.serverId(),
        domain.status(),
        domain.selected(),
        domain.contentType(),
        domain.sizeBytes(),
        crop.width(),
        crop.height(),
        crop.centerX(),
        crop.centerY(),
        crop.radius(),
        domain.imageObject(),
        domain.thumbnailState(),
        domain.thumbnailObject(),
        domain.rejectionReason(),
        domain.uploadExpiresAt(),
        domain.createdBy(),
        domain.createdAt());
  }

  public ServerIconUpload toDomain(ServerIconUploadEntity entity) {
    return new ServerIconUpload(
        entity.getUploadId(),
        entity.getServerId(),
        entity.getStatus(),
        entity.isSelected(),
        entity.getContentType(),
        entity.getSizeBytes(),
        new IconCrop(
            entity.getCropWidth(),
            entity.getCropHeight(),
            entity.getCropCenterX(),
            entity.getCropCenterY(),
            entity.getCropRadius()),
        entity.getImageObject(),
        entity.getThumbnailState(),
        entity.getThumbnailObject(),
        entity.getRejectionReason(),
        entity.getUploadExpiresAt(),
        entity.getCreatedBy(),
        entity.getCreatedAt());
  }
}
