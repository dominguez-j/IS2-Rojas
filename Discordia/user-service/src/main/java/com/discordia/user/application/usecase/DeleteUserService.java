package com.discordia.user.application.usecase;

import com.discordia.user.application.command.DeleteUserCommand;
import com.discordia.user.application.port.in.DeleteUserUseCase;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DeleteUserService implements DeleteUserUseCase {
  private final UserRepositoryPort userRepositoryPort;

  @Override
  public void execute(DeleteUserCommand command) {
    User user =
        userRepositoryPort
            .findByUsername(command.username())
            .orElseThrow(() -> new UserNotFoundException("User not found"));

    if (!user.username().equals(command.deletedBy())) {
      throw new AccessDeniedException("User is not the owner");
    }

    User deletedUser =
        new User(
            user.email(),
            user.username(),
            user.password(),
            user.accountStatus(),
            user.platformRole(),
            user.createdAt(),
            user.updatedAt(),
            user.updatedBy(),
            Instant.now().truncatedTo(ChronoUnit.MICROS),
            command.deletedBy());

    userRepositoryPort.save(deletedUser);
  }
}
