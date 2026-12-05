package com.discordia.user.application.query.getprofile;

import static com.discordia.user.TestIds.TWO;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Alias;
import com.discordia.user.domain.model.valueObject.CreationDate;
import com.discordia.user.domain.model.valueObject.Description;
import com.discordia.user.domain.model.valueObject.ProfileMetadata;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class GetUserProfileMapperTest {
  private final GetUserProfileMapper mapper = Mappers.getMapper(GetUserProfileMapper.class);

  @Test
  void shouldMapDomainProfileAndPrivateEmailToApplicationResult() {
    Instant createdAt = Instant.parse("2026-09-29T12:00:00Z");
    UserProfile profile =
        new UserProfile(
            TWO,
            new Username("testuser"),
            new Alias("Test User"),
            new Description("About"),
            UserProfileState.IDLE,
            "",
            new ProfileMetadata(new CreationDate(createdAt), null, null));

    var result = mapper.toDetails(profile, "owner@example.com");

    assertEquals(TWO, result.profileId());
    assertEquals("testuser", result.username());
    assertEquals("Test User", result.alias());
    assertEquals("About", result.description());
    assertEquals(UserProfileState.IDLE, result.state());
    assertEquals(createdAt, result.createdAt());
    assertEquals("owner@example.com", result.email());
  }
}
