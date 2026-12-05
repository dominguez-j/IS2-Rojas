package com.discordia.user.domain.modelService.profile;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProfileVisibilityServiceTest {
  @Test
  void exposesPrivateEmailOnlyToTheProfileOwner() {
    var profile =
        new UserProfile(
            UUID.randomUUID(),
            new Username("owner"),
            new Alias("Owner"),
            new Description(""),
            UserProfileState.ONLINE,
            "",
            new ProfileMetadata(new CreationDate(Instant.now()), null, null));
    var service = new ProfileVisibilityServiceImpl();
    assertThat(
            service.findOwnerEmailVisibleToProfileRequester(
                profile, new Username("owner"), "owner@example.com"))
        .contains("owner@example.com");
    assertThat(
            service.findOwnerEmailVisibleToProfileRequester(
                profile, new Username("someone"), "owner@example.com"))
        .isEmpty();
    assertThat(service.findOwnerEmailVisibleToProfileRequester(profile, null, "owner@example.com"))
        .isEmpty();
    assertThat(
            service.findOwnerEmailVisibleToProfileRequester(profile, new Username("owner"), null))
        .isEmpty();
  }
}
