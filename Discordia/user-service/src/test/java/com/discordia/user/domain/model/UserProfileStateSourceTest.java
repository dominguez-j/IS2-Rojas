package com.discordia.user.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.user.domain.exception.InvalidProfileStateSourceException;
import com.discordia.user.domain.model.valueObject.Alias;
import com.discordia.user.domain.model.valueObject.CreationDate;
import com.discordia.user.domain.model.valueObject.Description;
import com.discordia.user.domain.model.valueObject.ProfileMetadata;
import com.discordia.user.domain.model.valueObject.UserProfileChanges;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.UserProfileStateSource;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserProfileStateSourceTest {
  private static final Instant NOW = Instant.parse("2026-11-26T12:00:00Z");

  @Test
  void inactivityTurnsOnlineIntoAutomaticIdleAndActivityUndoesIt() {
    var profile = profile(UserProfileState.ONLINE, UserProfileStateSource.MANUAL);

    profile.update(inactivity(UserProfileState.IDLE), NOW);
    assertThat(profile.state()).isEqualTo(UserProfileState.IDLE);
    assertThat(profile.stateSource()).isEqualTo(UserProfileStateSource.INACTIVITY);

    profile.update(inactivity(UserProfileState.ONLINE), NOW);
    assertThat(profile.state()).isEqualTo(UserProfileState.ONLINE);
    assertThat(profile.stateSource()).isEqualTo(UserProfileStateSource.MANUAL);
  }

  @Test
  void inactivityKeepsEveryManualChoice() {
    for (var manual :
        new UserProfileState[] {
          UserProfileState.IDLE, UserProfileState.DO_NOT_DISTURB, UserProfileState.HIDDEN
        }) {
      var profile = profile(manual, UserProfileStateSource.MANUAL);

      profile.update(inactivity(UserProfileState.IDLE), NOW);
      profile.update(inactivity(UserProfileState.ONLINE), NOW);

      assertThat(profile.state()).isEqualTo(manual);
      assertThat(profile.stateSource()).isEqualTo(UserProfileStateSource.MANUAL);
    }
  }

  @Test
  void aManualChangeAlwaysAppliesAndClearsTheAutomaticMark() {
    var profile = profile(UserProfileState.IDLE, UserProfileStateSource.INACTIVITY);

    profile.update(new UserProfileChanges(null, null, UserProfileState.IDLE, null, null), NOW);

    assertThat(profile.state()).isEqualTo(UserProfileState.IDLE);
    assertThat(profile.stateSource()).isEqualTo(UserProfileStateSource.MANUAL);
  }

  @Test
  void inactivityIsOnlyKeptTogetherWithIdle() {
    var restored = profile(UserProfileState.ONLINE, UserProfileStateSource.INACTIVITY);
    assertThat(restored.stateSource()).isEqualTo(UserProfileStateSource.MANUAL);
  }

  @Test
  void rejectsASourceWithoutStateOrForAnotherState() {
    assertThatThrownBy(
            () -> new UserProfileChanges(new Alias("abc"), null, null, null, inactivitySource()))
        .isInstanceOf(InvalidProfileStateSourceException.class);
    assertThatThrownBy(
            () ->
                new UserProfileChanges(
                    null, null, UserProfileState.HIDDEN, null, inactivitySource()))
        .isInstanceOf(InvalidProfileStateSourceException.class);
  }

  private static UserProfileStateSource inactivitySource() {
    return UserProfileStateSource.INACTIVITY;
  }

  private static UserProfileChanges inactivity(UserProfileState state) {
    return new UserProfileChanges(null, null, state, null, inactivitySource());
  }

  private static UserProfile profile(UserProfileState state, UserProfileStateSource source) {
    return new UserProfile(
        UUID.randomUUID(),
        new Username("mateo"),
        new Alias("Mateo"),
        new Description(""),
        state,
        source,
        "",
        new ProfileMetadata(new CreationDate(NOW.minusSeconds(60)), null, null));
  }
}
