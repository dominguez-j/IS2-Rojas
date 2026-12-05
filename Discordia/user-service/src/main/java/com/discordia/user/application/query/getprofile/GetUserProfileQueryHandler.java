package com.discordia.user.application.query.getprofile;

import com.discordia.user.application.result.UserProfileDetails;

public interface GetUserProfileQueryHandler {
  UserProfileDetails handle(GetUserProfileQuery query);
}
