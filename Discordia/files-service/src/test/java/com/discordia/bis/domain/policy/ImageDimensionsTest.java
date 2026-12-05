package com.discordia.bis.domain.policy;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.exception.InvalidImageDimensions;
import com.discordia.bis.domain.model.valueObject.ImageDimensions;
import com.discordia.bis.domain.policy.image.DimensionLimitValidator;
import com.discordia.bis.domain.policy.image.PixelCountValidator;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class ImageDimensionsTest {
  @Test
  void acceptsInclusiveLimitsAndPreservesTheInput() {
    var dimensions = new ImageDimensions(4000, 2500);
    assertThat(
            dimensions
                .apply(new DimensionLimitValidator(8192))
                .apply(new PixelCountValidator(10_000_000)))
        .isSameAs(dimensions);
    assertThat(new ImageDimensions(8192, 1).apply(new DimensionLimitValidator(8192)))
        .isEqualTo(new ImageDimensions(8192, 1));
  }

  @Test
  void rejectsEitherExcessiveDirectionAndPixelCountWithoutOverflow() {
    var dimensionRule = new DimensionLimitValidator(8192);
    assertThatThrownBy(() -> new ImageDimensions(8193, 1).apply(dimensionRule))
        .isInstanceOf(ImageInspectionRejected.class)
        .extracting("reason")
        .isEqualTo("DIMENSIONS_OUT_OF_RANGE");
    assertThatThrownBy(() -> new ImageDimensions(1, 8193).apply(dimensionRule))
        .isInstanceOf(ImageInspectionRejected.class);
    assertThatThrownBy(
            () -> new ImageDimensions(4001, 2500).apply(new PixelCountValidator(10_000_000)))
        .isInstanceOf(ImageInspectionRejected.class)
        .extracting("reason")
        .isEqualTo("PIXEL_COUNT_OUT_OF_RANGE");
    var enormous = new ImageDimensions(Integer.MAX_VALUE, Integer.MAX_VALUE);
    assertThat(enormous.pixelCount()).isEqualTo(4_611_686_014_132_420_609L);
    assertThatThrownBy(() -> enormous.apply(new PixelCountValidator(10_000_000)))
        .isInstanceOf(ImageInspectionRejected.class);
  }

  @Test
  void composesAdditionalValidatorsAndStopsAtFirstNegative() {
    var reached = new AtomicBoolean();
    Validator<ImageDimensions> negative =
        dimensions -> {
          throw new ImageInspectionRejected("DIMENSIONS_OUT_OF_RANGE");
        };
    Validator<ImageDimensions> later = dimensions -> reached.set(true);
    assertThatThrownBy(() -> new ImageDimensions(1, 1).apply(negative).apply(later))
        .isInstanceOf(ImageInspectionRejected.class);
    assertThat(reached).isFalse();
    assertThatThrownBy(() -> new ImageDimensions(0, 1)).isInstanceOf(InvalidImageDimensions.class);
    assertThatThrownBy(() -> new ImageDimensions(1, -1)).isInstanceOf(InvalidImageDimensions.class);
    assertThatThrownBy(() -> new ImageDimensions(1, 1).apply(null))
        .isInstanceOf(NullPointerException.class);
  }
}
