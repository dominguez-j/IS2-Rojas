package com.discordia.user.application.query.getavatarthumbnail;

import com.discordia.user.application.result.AvatarThumbnailDetails;

public interface GetAvatarThumbnailQueryHandler {
  AvatarThumbnailDetails handle(GetAvatarThumbnailQuery query);
}
