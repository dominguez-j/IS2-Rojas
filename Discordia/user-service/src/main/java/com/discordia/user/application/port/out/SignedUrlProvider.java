package com.discordia.user.application.port.out;

import com.discordia.user.application.result.SignedDownloadUrl;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.Username;

public interface SignedUrlProvider {
  SignedUploadUrl createAvatarUploadUrl(Username owner, AvatarContentType contentType);

  SignedDownloadUrl createAvatarDownloadUrl(AvatarObject object);

  /** Firma una miniatura servible con vigencia acotada, independiente de la URL del original. */
  SignedDownloadUrl createAvatarThumbnailDownloadUrl(AvatarObject object);
}
