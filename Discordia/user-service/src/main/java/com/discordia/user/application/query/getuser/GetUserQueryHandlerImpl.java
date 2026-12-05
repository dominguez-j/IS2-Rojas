package com.discordia.user.application.query.getuser;

import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class GetUserQueryHandlerImpl implements GetUserQueryHandler {
  private final UserRepositoryPort userRepository;

  @Override
  public User handle(GetUserQuery query) {
    if (!query.username().equals(query.requesterUsername())) {
      throw new UserAccessDeniedException("User is not the owner");
    }

    return userRepository
        .findByUsername(query.username())
        .filter(user -> user.deletedAt() == null)
        .orElseThrow(() -> new UserNotFoundException("User not found or deleted"));
  }
}
