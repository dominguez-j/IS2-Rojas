package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.MISSING;
import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.DeleteUserCommand;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class DeleteUserServiceTest {

  @Mock private UserRepositoryPort userRepositoryPort;

  @InjectMocks private DeleteUserService deleteUserService;

  @Test
  void shouldSoftDeleteUserSuccessfullyWhenOwnerRequests() {
    User existingUser =
        new User(
            "test@example.com", TEST_USER, "Password123", Instant.now(), null, null, null, null);

    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.of(existingUser));

    DeleteUserCommand command = new DeleteUserCommand(TEST_USER, TEST_USER);
    deleteUserService.execute(command);

    verify(userRepositoryPort).save(any(User.class));
  }

  @Test
  void shouldThrowExceptionWhenRequesterIsNotOwner() {
    User existingUser =
        new User(
            "test@example.com", TEST_USER, "Password123", Instant.now(), null, null, null, null);

    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.of(existingUser));

    DeleteUserCommand command = new DeleteUserCommand(TEST_USER, OTHER_USER);
    assertThrows(AccessDeniedException.class, () -> deleteUserService.execute(command));

    verify(userRepositoryPort, never()).save(any());
  }

  @Test
  void shouldThrowNotFoundWhenUserDoesNotExist() {
    when(userRepositoryPort.findByUsername(MISSING)).thenReturn(Optional.empty());

    DeleteUserCommand command = new DeleteUserCommand(MISSING, MISSING);
    assertThrows(UserNotFoundException.class, () -> deleteUserService.execute(command));

    verify(userRepositoryPort, never()).save(any());
  }
}
