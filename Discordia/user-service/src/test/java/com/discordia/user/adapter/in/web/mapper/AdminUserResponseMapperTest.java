package com.discordia.user.adapter.in.web.mapper;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.discordia.user.adapter.in.web.dto.AdminUserPageResponse;
import com.discordia.user.adapter.in.web.dto.AdminUserResponse;
import com.discordia.user.application.result.AdminUserPage;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class AdminUserResponseMapperTest {

  private final AdminUserResponseMapper mapper = Mappers.getMapper(AdminUserResponseMapper.class);

  @Test
  void shouldMapUserToAdminResponse() {
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User domain =
        new User(
            "test@example.com",
            TEST_USER,
            "Pass123",
            AccountStatus.SUSPENDED,
            PlatformRole.STAFF,
            now,
            null,
            null,
            null,
            null);

    AdminUserResponse response = mapper.toResponse(domain);

    assertEquals("testuser", response.username());
    assertEquals("test@example.com", response.email());
    assertEquals("SUSPENDED", response.status());
    assertEquals("STAFF", response.role());
    assertEquals(now, response.createdAt());
  }

  @Test
  void shouldMapPageAndItsContent() {
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User domain =
        new User(
            "test@example.com",
            TEST_USER,
            "Pass123",
            AccountStatus.ACTIVE,
            PlatformRole.USER,
            now,
            null,
            null,
            null,
            null);

    AdminUserPageResponse page =
        mapper.toPageResponse(new AdminUserPage(List.of(domain), 1, 20, 42, 3));

    assertEquals(1, page.page());
    assertEquals(20, page.size());
    assertEquals(42L, page.totalElements());
    assertEquals(3, page.totalPages());
    assertTrue(page.content().stream().anyMatch(content -> content.username().equals("testuser")));
  }
}
