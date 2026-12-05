package com.discordia.user.domain.model.valueObject;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidAvatarCropException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AvatarCropTest {
  @ParameterizedTest
  @CsvSource({
    "1,1,5000,5000,10000",
    "100000,100000,5000,5000,10000",
    "100000,1,1,5000,10000",
    "1920,1080,5000,5000,8000",
    "100,100,2500,7500,5000",
    "100,100,5000,5000,1"
  })
  void acceptsContainedCirclesIncludingExactEdges(int w, int h, int x, int y, int r) {
    assertThat(new AvatarCrop(w, h, x, y, r)).isEqualTo(new AvatarCrop(w, h, x, y, r));
  }

  @ParameterizedTest
  @CsvSource({
    "0,100,5000,5000,100",
    "100001,100,5000,5000,100",
    "100,0,5000,5000,100",
    "100,100001,5000,5000,100",
    "100,100,-1,5000,100",
    "100,100,10001,5000,100",
    "100,100,5000,-1,100",
    "100,100,5000,10001,100",
    "100,100,5000,5000,0",
    "100,100,5000,5000,10001",
    "100,100,0,5000,1",
    "100,100,10000,5000,1",
    "100,100,5000,0,1",
    "100,100,5000,10000,1",
    "100,100,2499,5000,5000",
    "100,100,5000,7501,5000",
    "2147483647,100,5000,5000,100"
  })
  void rejectsOutOfBoundsValuesAndCircles(int w, int h, int x, int y, int r) {
    assertThatThrownBy(() -> new AvatarCrop(w, h, x, y, r))
        .isInstanceOf(InvalidAvatarCropException.class);
  }

  @Test
  void requiresEveryFieldAndChangeTarget() {
    for (int i = 0; i < 2; i++) {
      Integer[] fields = {100, 100, 5000, 5000, 10000};
      fields[i] = null;
      assertThatThrownBy(
              () -> new AvatarCrop(fields[0], fields[1], fields[2], fields[3], fields[4]))
          .isInstanceOf(InvalidAvatarCropException.class);
    }
    var crop = new AvatarCrop(100, 100, 5000, 5000, 10000);
    assertThatThrownBy(() -> new AvatarCropChange(null, crop))
        .isInstanceOf(InvalidAvatarCropException.class);
    assertThatThrownBy(() -> new AvatarCropChange(UUID.randomUUID(), null))
        .isInstanceOf(InvalidAvatarCropException.class);
  }

  @Test
  void defaultsEachCenterAndChoosesTheLargestRepresentableContainedRadius() {
    assertThat(new AvatarCrop(1920, 1080, null, null, null))
        .isEqualTo(new AvatarCrop(1920, 1080, 5000, 5000, 10000));
    assertThat(new AvatarCrop(100, 200, 2500, null, null))
        .isEqualTo(new AvatarCrop(100, 200, 2500, 5000, 5000));
    assertThat(new AvatarCrop(200, 100, null, 7500, null))
        .isEqualTo(new AvatarCrop(200, 100, 5000, 7500, 5000));
    var crop = new AvatarCrop(3, 2, 3333, null, null);
    assertThat(crop.radius()).isEqualTo(9999);
    assertThatThrownBy(() -> new AvatarCrop(3, 2, 3333, 5000, 10000))
        .isInstanceOf(InvalidAvatarCropException.class);
    assertThatThrownBy(() -> new AvatarCrop(100, 100, 0, null, null))
        .isInstanceOf(InvalidAvatarCropException.class);
    assertThatThrownBy(() -> new AvatarCrop(100, 100, null, -1, null))
        .isInstanceOf(InvalidAvatarCropException.class);
  }

  @Test
  void keepsCropAcrossValidationCancellationAndSupersession() {
    var crop = new AvatarCrop(1920, 1080, 5000, 5000, 8000);
    var pending = upload(1).withCrop(crop);
    var valid = pending.applyImageValidationResult(approved(pending), true);
    assertThat(valid.crop()).isEqualTo(crop);
    assertThat(valid.supersede().crop()).isEqualTo(crop);
    assertThat(valid.cancel("REMOVED", NOW).crop()).isEqualTo(crop);
    assertThat(pending.expireIfUnconfirmed(pending.confirmationDeadline()).crop()).isEqualTo(crop);
    assertThat(pending.applyImageValidationResult(rejected(pending), false).crop()).isEqualTo(crop);
    assertThatThrownBy(() -> pending.withCrop(null)).isInstanceOf(InvalidAvatarCropException.class);
  }
}
