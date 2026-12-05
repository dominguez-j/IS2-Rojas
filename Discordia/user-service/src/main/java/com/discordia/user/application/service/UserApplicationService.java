package com.discordia.user.application.service;

import com.discordia.user.application.command.CreateUserCommand;
import com.discordia.user.application.command.DeleteUserCommand;
import com.discordia.user.application.command.GetUserCommand;
import com.discordia.user.application.command.GetUsersByIdsCommand;
import com.discordia.user.application.command.UpdateUserCommand;
import com.discordia.user.application.port.in.CreateUserUseCase;
import com.discordia.user.application.port.in.DeleteUserUseCase;
import com.discordia.user.application.port.in.GetUserUseCase;
import com.discordia.user.application.port.in.GetUsersByIdsUseCase;
import com.discordia.user.application.port.in.UpdateUserUseCase;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserApplicationService {
  private final CreateUserUseCase createUserUseCase;
  private final GetUserUseCase getUserUseCase;
  private final GetUsersByIdsUseCase getUsersByIdsUseCase;
  private final DeleteUserUseCase deleteUserUseCase;
  private final UpdateUserUseCase updateUserUseCase;

  public User createUser(String email, String username, String password) {
    CreateUserCommand command = new CreateUserCommand(email, username, password);
    return createUserUseCase.execute(command);
  }

  public User getPublicUser(String username) {
    return getUserUseCase.execute(new GetUserCommand(new Username(username)));
  }

  public List<User> getPublicUsers(List<String> usernames) {
    return getUsersByIdsUseCase.execute(
        new GetUsersByIdsCommand(usernames.stream().map(Username::new).toList()));
  }

  public void deleteUser(String username, String requesterUsername) {
    Username requested = new Username(username);
    Username requester = authenticatedUsername(requesterUsername);
    if (!requested.equals(requester)) {
      throw new org.springframework.security.access.AccessDeniedException("Access denied");
    }
    deleteUserUseCase.execute(new DeleteUserCommand(requested, requester));
  }

  public User updateUser(String username, String email, String requesterUsername) {
    Username requested = new Username(username);
    Username requester = authenticatedUsername(requesterUsername);
    if (!requester.equals(requested)) {
      throw new UserAccessDeniedException("User is not the owner");
    }
    UpdateUserCommand command = new UpdateUserCommand(requested, email, null, requester);
    return updateUserUseCase.execute(command);
  }

  private Username authenticatedUsername(String username) {
    try {
      return new Username(username);
    } catch (RuntimeException exception) {
      throw new UserAccessDeniedException("Invalid requester username");
    }
  }
}
