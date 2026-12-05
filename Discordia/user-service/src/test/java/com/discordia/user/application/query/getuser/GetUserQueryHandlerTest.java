package com.discordia.user.application.query.getuser;

import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GetUserQueryHandlerTest {

  @Mock private UserRepositoryPort userRepository;
  @InjectMocks private GetUserQueryHandlerImpl handler;

  @Test
  void shouldReturnActiveUserToOwner() {
    User user =
        new User("test@example.com", TEST_USER, "hash", Instant.now(), null, null, null, null);
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(user));

    User result = handler.handle(new GetUserQuery(TEST_USER, TEST_USER));

    assertEquals(user, result);
  }

  @Test
  void shouldRejectAnotherUserBeforeReadingPersistence() {
    GetUserQuery query = new GetUserQuery(TEST_USER, OTHER_USER);

    assertThrows(UserAccessDeniedException.class, () -> handler.handle(query));

    verify(userRepository, never()).findByUsername(TEST_USER);
  }

  @Test
  void shouldHideDeletedUser() {
    User deleted =
        new User(
            "test@example.com",
            TEST_USER,
            "hash",
            Instant.now(),
            null,
            null,
            Instant.now(),
            TEST_USER);
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(deleted));

    assertThrows(
        UserNotFoundException.class, () -> handler.handle(new GetUserQuery(TEST_USER, TEST_USER)));
  }
}
