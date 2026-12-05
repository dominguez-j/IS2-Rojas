package com.discordia.user.application.service;

import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.port.out.IntegrationEventPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.User;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class AdminUserServiceTest {
  private static final Instant NOW = Instant.parse("2026-10-03T12:00:00Z");

  private UserRepositoryPort users;
  private IntegrationEventPort events;
  private AdminUserService service;

  @BeforeEach
  void setUp() {
    users = Mockito.mock(UserRepositoryPort.class);
    events = Mockito.mock(IntegrationEventPort.class);
    service = new AdminUserService(users, events, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void suspendsAccountAndRequestsSessionRevocation() {
    User active = user(AccountStatus.ACTIVE);
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(active));
    when(users.save(Mockito.any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

    User result = service.suspend(TEST_USER.value(), OTHER_USER.value());

    assertEquals(AccountStatus.SUSPENDED, result.accountStatus());
    assertEquals(PlatformRole.USER, result.platformRole());
    assertEquals(OTHER_USER, result.updatedBy());
    verify(events).enqueueAccountSuspended(TEST_USER, NOW);
  }

  @Test
  void findsAccountForInvestigation() {
    User active = user(AccountStatus.ACTIVE);
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(active));

    assertEquals(active, service.find(TEST_USER.value()));
  }

  @Test
  void repeatedSuspensionIsIdempotent() {
    User suspended = user(AccountStatus.SUSPENDED);
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(suspended));

    User result = service.suspend(TEST_USER.value(), OTHER_USER.value());

    assertEquals(suspended, result);
    verify(users, never()).save(Mockito.any());
    verify(events, never()).enqueueAccountSuspended(Mockito.any(), Mockito.any());
  }

  @Test
  void reactivatesAccountWithoutPublishingRevocation() {
    User suspended = user(AccountStatus.SUSPENDED);
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(suspended));
    when(users.save(Mockito.any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

    User result = service.reactivate(TEST_USER.value(), OTHER_USER.value());

    assertEquals(AccountStatus.ACTIVE, result.accountStatus());
    verify(events, never()).enqueueAccountSuspended(Mockito.any(), Mockito.any());
  }

  private User user(AccountStatus status) {
    return new User(
        "test@example.com",
        TEST_USER,
        "hash",
        status,
        PlatformRole.USER,
        Instant.parse("2026-09-01T12:00:00Z"),
        null,
        null,
        null,
        null);
  }
}
