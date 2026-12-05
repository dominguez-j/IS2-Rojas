package com.discordia.user.adapter.out.persistence;

import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class UserMapperTest {

  private final UserMapper mapper = Mappers.getMapper(UserMapper.class);

  @Test
  void shouldMapDomainToEntityAndBack() {
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User domain =
        new User(
            "test@example.com",
            TEST_USER,
            "Pass123",
            now,
            now.plusSeconds(1),
            TEST_USER,
            now.plusSeconds(2),
            OTHER_USER);

    UserEntity entity = mapper.toEntity(domain);
    assertNotNull(entity);
    assertEquals(domain.email(), entity.getEmail());
    assertEquals(domain.username().value(), entity.getUsername());
    assertEquals(domain.password(), entity.getPassword());
    assertEquals(domain.createdAt(), entity.getCreatedAt());
    assertEquals(domain.updatedAt(), entity.getUpdatedAt());
    assertEquals(domain.updatedBy().value(), entity.getUpdatedBy());
    assertEquals(domain.deletedAt(), entity.getDeletedAt());
    assertEquals(domain.deletedBy().value(), entity.getDeletedBy());

    User mappedDomain = mapper.toDomain(entity);
    assertNotNull(mappedDomain);
    assertEquals(domain.email(), mappedDomain.email());
    assertEquals(domain.username(), mappedDomain.username());
    assertEquals(domain, mappedDomain);
  }
}
