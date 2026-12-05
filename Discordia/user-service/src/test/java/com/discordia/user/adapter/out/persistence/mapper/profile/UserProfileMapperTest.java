package com.discordia.user.adapter.out.persistence.mapper.profile;

import static com.discordia.user.TestIds.ONE;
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

class UserProfileMapperTest {
  private final UserProfileMapper mapper =
      org.mapstruct.factory.Mappers.getMapper(UserProfileMapper.class);

  @Test
  void shouldRoundTripProfile() {
    Instant created = Instant.parse("2026-09-29T12:00:00Z");
    UserProfile original =
        new UserProfile(
            ONE,
            new Username("testuser"),
            new Alias("Test User"),
            new Description("About"),
            UserProfileState.IDLE,
            "",
            new ProfileMetadata(new CreationDate(created), null, null));
    UserProfile mapped =
        mapper.reconstructProfileFromPersistence(mapper.mapProfileToPersistenceEntity(original));
    assertEquals(original.profileId(), mapped.profileId());
    assertEquals(original.username(), mapped.username());
    assertEquals(original.alias(), mapped.alias());
    assertEquals(original.description(), mapped.description());
    assertEquals(original.state(), mapped.state());
    assertEquals(original.metadata(), mapped.metadata());
  }
}
