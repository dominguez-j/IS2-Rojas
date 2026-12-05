package com.discordia.user.adapter.in.web.mapper;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.discordia.user.adapter.in.web.dto.CreateUserRequest;
import com.discordia.user.adapter.in.web.dto.PublicUserResponse;
import com.discordia.user.adapter.in.web.dto.UserResponse;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class UserResponseMapperTest {

  private final UserResponseMapper mapper = Mappers.getMapper(UserResponseMapper.class);

  @Test
  void shouldMapCreateUserRequestToDomain() {
    CreateUserRequest request = new CreateUserRequest("new@example.com", "newuser", "Password123");

    User domain = mapper.toDomain(request);

    assertNotNull(domain);
    assertEquals(request.email(), domain.email());
    assertEquals(request.username(), domain.username().value());
    assertEquals(request.password(), domain.password());
    assertNotNull(domain.createdAt());
  }

  @Test
  void shouldMapDomainToUserResponse() {
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User domain = new User("test@example.com", TEST_USER, "Pass123", now, null, null, null, null);

    UserResponse response = mapper.toResponse(domain);

    assertNotNull(response);
    assertEquals(domain.email(), response.email());
    assertEquals(domain.username().value(), response.username());
    assertEquals(domain.createdAt(), response.createdAt());
  }

  @Test
  void shouldMapDomainToPublicResponseWithoutEmail() {
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User domain = new User("test@example.com", TEST_USER, "Pass123", now, null, null, null, null);

    PublicUserResponse response = mapper.toPublicResponse(domain);

    assertNotNull(response);
    assertEquals(domain.username().value(), response.username());
    assertEquals(domain.createdAt(), response.createdAt());
  }
}
