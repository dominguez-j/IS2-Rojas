package com.discordia.user.application.service.avatar;

import com.discordia.user.application.port.out.AvatarThumbnailFeature;
import com.discordia.user.application.port.out.ThumbnailRefreshNotifier;
import com.discordia.user.domain.model.AvatarThumbnail;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AvatarThumbnailRefresh {
  private final AvatarThumbnailFeature feature;
  private final AvatarThumbnailRepositoryPort thumbnails;
  private final ThumbnailRefreshNotifier notifier;

  public void whenAvailable(AvatarUpload upload, AvatarThumbnail thumbnail) {
    if (feature.enabled()
        && upload.status() == AvatarUploadStatus.VALID
        && thumbnail.isServable()) {
      notifier.notifyAfterCommit(upload.owner(), upload.uploadId());
    }
  }

  public void whenApproved(AvatarUpload upload) {
    if (feature.enabled()
        && thumbnails.findById(upload.uploadId()).filter(AvatarThumbnail::isServable).isPresent()) {
      notifier.notifyAfterCommit(upload.owner(), upload.uploadId());
    }
  }
}
