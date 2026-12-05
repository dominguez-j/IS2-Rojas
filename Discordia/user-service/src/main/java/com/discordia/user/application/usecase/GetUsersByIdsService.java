package com.discordia.user.application.usecase;

import com.discordia.user.application.command.GetUsersByIdsCommand;
import com.discordia.user.application.port.in.GetUsersByIdsUseCase;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.User;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GetUsersByIdsService implements GetUsersByIdsUseCase {
  private final UserRepositoryPort userRepositoryPort;

  @Override
  public List<User> execute(GetUsersByIdsCommand command) {
    if (command.usernames() == null || command.usernames().isEmpty()) {
      return List.of();
    }
    return userRepositoryPort.findByUsernames(command.usernames());
  }
}
