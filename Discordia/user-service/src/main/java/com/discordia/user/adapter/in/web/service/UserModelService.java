package com.discordia.user.adapter.in.web.service;

import com.discordia.user.adapter.in.web.dto.UserResponse;
import java.security.Principal;

public interface UserModelService {

  UserResponse getByUsername(String username, Principal principal);
}
