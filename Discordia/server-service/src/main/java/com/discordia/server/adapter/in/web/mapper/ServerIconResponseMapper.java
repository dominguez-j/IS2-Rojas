package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.icon.ServerIconCropRequest;
import com.discordia.server.adapter.in.web.dto.icon.ServerIconCropResponse;
import com.discordia.server.adapter.in.web.dto.icon.ServerIconResponse;
import com.discordia.server.adapter.in.web.dto.icon.ServerIconUploadResponse;
import com.discordia.server.adapter.in.web.dto.icon.ServerIconUploadStatusResponse;
import com.discordia.server.application.result.icon.ServerIconUploadTicket;
import com.discordia.server.application.result.icon.ServerIconView;
import com.discordia.server.domain.model.IconCrop;
import com.discordia.server.domain.model.ServerIconUpload;
import org.springframework.stereotype.Component;

@Component
public class ServerIconResponseMapper {

  public IconCrop toCrop(ServerIconCropRequest crop) {
    return new IconCrop(crop.width(), crop.height(), crop.centerX(), crop.centerY(), crop.radius());
  }

  public ServerIconResponse toResponse(ServerIconView view) {
    return new ServerIconResponse(
        view.serverId(),
        view.uploadId(),
        view.imageUrl(),
        view.thumbnailUrl(),
        toResponse(view.crop()),
        view.urlsExpireAt().toString());
  }

  public ServerIconUploadResponse toResponse(ServerIconUploadTicket ticket) {
    var signed = ticket.signed();
    return new ServerIconUploadResponse(
        ticket.upload().uploadId(),
        ticket.upload().status().name(),
        new ServerIconUploadResponse.Upload(
            signed.url(), "PUT", signed.headers(), signed.expiresAt().toString()));
  }

  public ServerIconUploadStatusResponse toStatus(ServerIconUpload upload) {
    return new ServerIconUploadStatusResponse(
        upload.uploadId(),
        upload.status().name(),
        upload.isCurrent(),
        upload.thumbnailState().name(),
        upload.rejectionReason());
  }

  private static ServerIconCropResponse toResponse(IconCrop crop) {
    return new ServerIconCropResponse(
        crop.width(), crop.height(), crop.centerX(), crop.centerY(), crop.radius());
  }
}
