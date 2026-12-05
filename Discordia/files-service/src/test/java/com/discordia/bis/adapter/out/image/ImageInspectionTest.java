package com.discordia.bis.adapter.out.image;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.adapter.exception.IncompleteImageInspection;
import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.adapter.out.image.validator.DownloadedImageValidator;
import com.discordia.bis.adapter.out.image.validator.ImageSizeValidator;
import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.nio.ReadOnlyBufferException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class ImageInspectionTest {
  @Test
  void applyPreservesIdentityAndEachValidatorGetsAnIndependentCursor() {
    var source = new SourceImage(2, new byte[] {1, 2});
    var inspection = new ImageInspection(source);
    assertThat(
            inspection
                .apply(input -> assertThat(input.bytes().get()).isEqualTo((byte) 1))
                .apply(input -> assertThat(input.bytes().remaining()).isEqualTo(2)))
        .isSameAs(inspection);
    assertThat(inspection.source()).isSameAs(source);
    assertThat(inspection.bytes().isReadOnly()).isTrue();
    assertThatThrownBy(() -> inspection.bytes().put((byte) 3))
        .isInstanceOf(ReadOnlyBufferException.class);
  }

  @Test
  void firstContentRejectionStopsTheChainBeforeDownloadChecks() {
    var reached = new AtomicBoolean();
    var inspection = new ImageInspection(new SourceImage(5_000_001, new byte[0]));
    assertThatThrownBy(
            () ->
                inspection
                    .apply(new ImageSizeValidator(UploadKind.AVATAR))
                    .apply(new DownloadedImageValidator())
                    .apply(input -> reached.set(true)))
        .isInstanceOf(ImageInspectionRejected.class)
        .extracting("reason")
        .isEqualTo("SIZE_OUT_OF_RANGE");
    assertThat(reached).isFalse();
  }

  @Test
  void unexpectedFailuresRemainTechnicalAndMissingFactsAreNotContentRejections() {
    var inspection = new ImageInspection(new SourceImage(1, new byte[] {1}));
    var technical = new IllegalArgumentException("synthetic programming failure");
    assertThatThrownBy(
            () ->
                inspection.apply(
                    input -> {
                      throw technical;
                    }))
        .isSameAs(technical);
    assertThatThrownBy(inspection::header).isInstanceOf(IncompleteImageInspection.class);
    assertThatThrownBy(inspection::policy).isInstanceOf(IncompleteImageInspection.class);
    assertThatThrownBy(() -> inspection.apply(null)).isInstanceOf(NullPointerException.class);
  }
}
