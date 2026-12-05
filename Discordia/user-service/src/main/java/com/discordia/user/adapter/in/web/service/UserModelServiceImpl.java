package com.discordia.user.adapter.in.web.service;

import com.discordia.user.adapter.in.web.dto.UserResponse;
import com.discordia.user.adapter.in.web.mapper.UserResponseMapper;
import com.discordia.user.application.query.getuser.GetUserQuery;
import com.discordia.user.application.query.getuser.GetUserQueryHandler;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.valueObject.Username;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserModelServiceImpl implements UserModelService {

  private final GetUserQueryHandler queryHandler;
  private final UserResponseMapper userMapper;

  @Override
  public UserResponse getByUsername(String username, Principal principal) {
    if (principal == null) {
      throw new UserAccessDeniedException("User is not authenticated");
    }

    Username requesterUsername;
    try {
      requesterUsername = new Username(principal.getName());
    } catch (RuntimeException exception) {
      throw new UserAccessDeniedException("Invalid requester username");
    }

    return userMapper.toResponse(
        queryHandler.handle(new GetUserQuery(new Username(username), requesterUsername)));
  }
}
