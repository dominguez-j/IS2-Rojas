package com.discordia.user.application.service;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.command.GetUserCommand;
import com.discordia.user.application.command.GetUsersByIdsCommand;
import com.discordia.user.application.port.in.GetUserUseCase;
import com.discordia.user.application.port.in.GetUsersByIdsUseCase;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserApplicationServiceTest {

  @Mock private GetUserUseCase getUserUseCase;

  @Mock private GetUsersByIdsUseCase getUsersByIdsUseCase;

  @InjectMocks private UserApplicationService userApplicationService;

  @Test
  void shouldGetPublicUser() {
    User user =
        new User("test@example.com", TEST_USER, "Pass123", Instant.now(), null, null, null, null);
    when(getUserUseCase.execute(any(GetUserCommand.class))).thenReturn(user);

    User result = userApplicationService.getPublicUser(TEST_USER.value());

    assertNotNull(result);
    verify(getUserUseCase).execute(any(GetUserCommand.class));
  }

  @Test
  void shouldGetPublicUsers() {
    User user =
        new User("test@example.com", TEST_USER, "Pass123", Instant.now(), null, null, null, null);
    when(getUsersByIdsUseCase.execute(any(GetUsersByIdsCommand.class))).thenReturn(List.of(user));

    List<User> result = userApplicationService.getPublicUsers(List.of(TEST_USER.value()));

    assertEquals(List.of(user), result);
    verify(getUsersByIdsUseCase).execute(any(GetUsersByIdsCommand.class));
  }
}
