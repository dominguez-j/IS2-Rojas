package com.discordia.user.application.service;

import com.discordia.user.domain.model.valueObject.Username;

public interface AvatarProfileAccess {
  void requireReadable(Username owner, Username requester);

  void requireOwner(Username owner, Username requester);
}
