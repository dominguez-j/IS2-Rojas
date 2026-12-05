package com.discordia.user.application.usecase;

import com.discordia.user.application.command.GetUserCommand;
import com.discordia.user.application.port.in.GetUserUseCase;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GetUserService implements GetUserUseCase {
  private final UserRepositoryPort userRepositoryPort;

  @Override
  public User execute(GetUserCommand command) {
    Optional<User> user = userRepositoryPort.findByUsername(command.username());

    if (user.isEmpty() || user.get().deletedAt() != null) {
      throw new UserNotFoundException("User not found or deleted");
    }
    return user.get();
  }
}
