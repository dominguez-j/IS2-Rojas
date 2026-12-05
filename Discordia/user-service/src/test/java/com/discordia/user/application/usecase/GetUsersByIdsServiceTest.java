package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.ALICE;
import static com.discordia.user.TestUsernames.BOB;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import com.discordia.user.application.command.GetUsersByIdsCommand;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GetUsersByIdsServiceTest {

  @Mock private UserRepositoryPort userRepositoryPort;

  @InjectMocks private GetUsersByIdsService getUsersByIdsService;

  @Test
  void shouldReturnUsersForGivenIds() {
    User first = new User("a@example.com", ALICE, "Pass123", Instant.now(), null, null, null, null);
    User second = new User("b@example.com", BOB, "Pass123", Instant.now(), null, null, null, null);

    when(userRepositoryPort.findByUsernames(List.of(ALICE, BOB)))
        .thenReturn(List.of(first, second));

    List<User> result = getUsersByIdsService.execute(new GetUsersByIdsCommand(List.of(ALICE, BOB)));

    assertEquals(List.of(first, second), result);
  }

  @Test
  void shouldReturnEmptyListWhenNoIdsProvided() {
    List<User> result = getUsersByIdsService.execute(new GetUsersByIdsCommand(List.of()));

    assertEquals(List.of(), result);
  }
}
