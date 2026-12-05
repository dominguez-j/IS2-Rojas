package com.discordia.user.application.query.getavatarattempt;

import com.discordia.user.application.result.AvatarAttemptDetails;

public interface GetAvatarAttemptQueryHandler {
  AvatarAttemptDetails handle(GetAvatarAttemptQuery query);
}
