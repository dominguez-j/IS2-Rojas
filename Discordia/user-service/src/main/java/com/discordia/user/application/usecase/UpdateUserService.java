package com.discordia.user.application.usecase;

import com.discordia.user.application.command.UpdateUserCommand;
import com.discordia.user.application.port.in.UpdateUserUseCase;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserAlreadyExistsException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Email;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class UpdateUserService implements UpdateUserUseCase {

  private final UserRepositoryPort userRepositoryPort;

  public UpdateUserService(UserRepositoryPort userRepositoryPort) {
    this.userRepositoryPort = userRepositoryPort;
  }

  @Override
  public User execute(UpdateUserCommand command) {
    Optional<User> user = userRepositoryPort.findByUsername(command.username());

    if (user.isEmpty() || user.get().deletedAt() != null) {
      throw new UserNotFoundException("User not found or deleted");
    }

    User current = user.get();
    String email = command.email() == null ? current.email() : new Email(command.email()).value();

    if (command.email() != null) {
      Optional<User> userWithEmail = userRepositoryPort.findByEmail(email);
      if (userWithEmail.isPresent() && !userWithEmail.get().username().equals(command.username())) {
        throw new UserAlreadyExistsException("Email already in use");
      }
    }

    User updated =
        new User(
            email,
            current.username(),
            command.password() != null ? command.password() : current.password(),
            current.accountStatus(),
            current.platformRole(),
            current.createdAt(),
            Instant.now(),
            command.updatedBy(),
            current.deletedAt(),
            current.deletedBy());

    return userRepositoryPort.save(updated);
  }
}
