package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.icon.ServerIconCropInvalidException;
import org.junit.jupiter.api.Test;

class IconCropTest {

  @Test
  void centersAndUsesTheLargestRadiusWhenOmitted() {
    var crop = new IconCrop(400, 200, null, null, null);

    assertThat(crop.centerX()).isEqualTo(5000);
    assertThat(crop.centerY()).isEqualTo(5000);
    assertThat(crop.radius()).isEqualTo(10_000);
  }

  @Test
  void limitsTheDefaultRadiusToTheClosestEdge() {
    var crop = new IconCrop(200, 200, 2500, 5000, null);

    assertThat(crop.radius()).isEqualTo(5000);
  }

  @Test
  void rejectsCirclesThatDoNotFitOrOutOfRangeValues() {
    assertThatThrownBy(() -> new IconCrop(200, 200, 2500, 5000, 6000))
        .isInstanceOf(ServerIconCropInvalidException.class);
    assertThatThrownBy(() -> new IconCrop(null, 200, null, null, null))
        .isInstanceOf(ServerIconCropInvalidException.class);
    assertThatThrownBy(() -> new IconCrop(0, 200, null, null, null))
        .isInstanceOf(ServerIconCropInvalidException.class);
    assertThatThrownBy(() -> new IconCrop(200, 200, 10_001, null, null))
        .isInstanceOf(ServerIconCropInvalidException.class);
    assertThatThrownBy(() -> new IconCrop(200, 200, null, null, 0))
        .isInstanceOf(ServerIconCropInvalidException.class);
  }
}
