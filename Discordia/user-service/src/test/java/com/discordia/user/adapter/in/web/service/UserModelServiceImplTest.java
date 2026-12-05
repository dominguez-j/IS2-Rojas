package com.discordia.user.adapter.in.web.service;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.adapter.in.web.dto.UserResponse;
import com.discordia.user.adapter.in.web.mapper.UserResponseMapper;
import com.discordia.user.application.query.getuser.GetUserQuery;
import com.discordia.user.application.query.getuser.GetUserQueryHandler;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.User;
import java.security.Principal;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class UserModelServiceImplTest {

  private GetUserQueryHandler queryHandler;
  private UserResponseMapper userMapper;
  private UserModelService modelService;

  @BeforeEach
  void setUp() {
    queryHandler = org.mockito.Mockito.mock(GetUserQueryHandler.class);
    userMapper = org.mockito.Mockito.mock(UserResponseMapper.class);
    modelService = new UserModelServiceImpl(queryHandler, userMapper);
  }

  @Test
  void shouldTransformWebInputIntoQuery() {
    User user =
        new User("test@example.com", TEST_USER, "hash", Instant.now(), null, null, null, null);
    UserResponse response = new UserResponse("testuser", "test@example.com", user.createdAt());
    when(queryHandler.handle(any())).thenReturn(user);
    when(userMapper.toResponse(user)).thenReturn(response);
    Principal principal = TEST_USER::value;

    UserResponse result = modelService.getByUsername(" TestUser ", principal);

    ArgumentCaptor<GetUserQuery> captor = ArgumentCaptor.forClass(GetUserQuery.class);
    verify(queryHandler).handle(captor.capture());
    assertEquals(TEST_USER, captor.getValue().username());
    assertEquals(TEST_USER, captor.getValue().requesterUsername());
    assertEquals(response, result);
  }

  @Test
  void shouldRejectMissingOrInvalidPrincipal() {
    assertThrows(
        UserAccessDeniedException.class, () -> modelService.getByUsername("testuser", null));
    assertThrows(
        UserAccessDeniedException.class, () -> modelService.getByUsername("testuser", () -> "ab"));
  }
}
