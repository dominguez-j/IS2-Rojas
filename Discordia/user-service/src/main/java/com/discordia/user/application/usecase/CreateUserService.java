package com.discordia.user.application.usecase;

import com.discordia.user.application.command.CreateUserCommand;
import com.discordia.user.application.command.createprofile.CreateUserProfileCommand;
import com.discordia.user.application.command.createprofile.CreateUserProfileCommandHandler;
import com.discordia.user.application.port.in.CreateUserUseCase;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserAlreadyExistsException;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Email;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CreateUserService implements CreateUserUseCase {
  private final UserRepositoryPort userRepositoryPort;
  private final PasswordHasher passwordHasher;
  private final CreateUserProfileCommandHandler createProfile;

  @Override
  public User execute(CreateUserCommand command) {
    String email = new Email(command.email()).value();
    Username username = new Username(command.username());
    Optional<User> existingByEmail = userRepositoryPort.findByEmail(email);
    if (existingByEmail.isPresent()) {
      User user = existingByEmail.get();
      if (user.deletedAt() != null) {
        if (!user.username().equals(username)) {
          throw new UserAlreadyExistsException("Email belongs to another username");
        }
        User reactivated =
            new User(
                email,
                user.username(),
                passwordHasher.hash(command.password()),
                user.createdAt(),
                null,
                null,
                null,
                null);
        return withProfile(userRepositoryPort.save(reactivated));
      }
      throw new UserAlreadyExistsException("Email already in use");
    }

    Optional<User> existingByUsername = userRepositoryPort.findByUsername(username);
    if (existingByUsername.isPresent()) {
      User user = existingByUsername.get();
      if (user.deletedAt() != null) {
        User reactivated =
            new User(
                email,
                username,
                passwordHasher.hash(command.password()),
                user.createdAt(),
                null,
                null,
                null,
                null);
        return withProfile(userRepositoryPort.save(reactivated));
      }
      throw new UserAlreadyExistsException("Username already in use");
    }

    User newUser = new User(email, username.value(), passwordHasher.hash(command.password()));
    return withProfile(userRepositoryPort.create(newUser));
  }

  private User withProfile(User saved) {
    createProfile.handle(
        CreateUserProfileCommand.builder()
            .username(saved.username().value())
            .createdAt(saved.createdAt())
            .build());
    return saved;
  }
}
