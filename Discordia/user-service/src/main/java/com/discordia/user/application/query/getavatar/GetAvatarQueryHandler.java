package com.discordia.user.application.query.getavatar;

import com.discordia.user.application.result.AvatarDetails;

public interface GetAvatarQueryHandler {
  AvatarDetails handle(GetAvatarQuery query);
}
