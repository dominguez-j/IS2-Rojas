package com.discordia.user.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidAvatarColorException;
import com.discordia.user.domain.model.valueObject.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class AvatarSettingsTest {
  @Test
  void preservesMonotonicRemovalWatermarkAndIndependentColor() {
    var settings = new AvatarSettings(new Username("testuser"), null, 4);
    var changed = settings.changeColor(new AvatarColor("#abcdef")).removeThrough(2);
    assertThat(changed.removedThroughSequence()).isEqualTo(4);
    assertThat(changed.fallbackColor().value()).isEqualTo("#ABCDEF");
    assertThat(changed.excludes(4)).isTrue();
    assertThat(changed.excludes(5)).isFalse();
    assertThat(changed.removeThrough(6).fallbackColor()).isEqualTo(changed.fallbackColor());
    assertThatThrownBy(() -> settings.removeThrough(-1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> settings.changeColor(null)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new AvatarSettings(null, null, 0))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new AvatarSettings(new Username("testuser"), null, -1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void onlyAcceptsSixDigitHexColorsAndRejectsRemovedRejections() {
    Stream.of(null, "", "red", "#FFF", "#12345678", "#12345G", "#123456\0")
        .forEach(
            value ->
                assertThatThrownBy(() -> new AvatarColor(value))
                    .isInstanceOf(InvalidAvatarColorException.class));
    var attempt = com.discordia.user.AvatarTestFixtures.upload(1);
    var rejected =
        attempt.applyImageValidationResult(
            com.discordia.user.AvatarTestFixtures.rejected(attempt), false);
    assertThatThrownBy(rejected::remove).isInstanceOf(IllegalStateException.class);
  }
}
