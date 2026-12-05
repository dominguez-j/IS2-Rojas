package com.discordia.bis.adapter.out.image;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.exception.ImageReaderUnavailable;
import com.discordia.bis.adapter.exception.IncompleteImageInspection;
import com.discordia.bis.adapter.out.image.model.ImageHeader;
import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.adapter.out.image.validator.ImageHeaderValidator;
import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.model.valueObject.ImageDimensions;
import com.discordia.bis.domain.model.valueObject.ImageFormat;
import com.discordia.bis.domain.policy.image.PngStructurePolicy;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.junit.jupiter.api.Test;

class ImageHeaderValidatorTest {
  private ImageInspection inspection() {
    var input = new ImageInspection(new SourceImage(1, new byte[] {1}));
    input.recordPolicy(new PngStructurePolicy());
    return input;
  }

  @Test
  void retainsOnlyHeaderFactsAndClosesResourcesOnSuccess() throws Exception {
    var reader = mock(ImageReader.class);
    var stream = configure(reader);
    var inspection = inspection();
    try (var imageIO = mockStatic(ImageIO.class)) {
      imageIO.when(() -> ImageIO.getImageReaders(any())).thenReturn(List.of(reader).iterator());
      assertThat(inspection.apply(new ImageHeaderValidator())).isSameAs(inspection);
      assertThat(inspection.header())
          .isEqualTo(new ImageHeader(ImageFormat.PNG, new ImageDimensions(4000, 2500)));
    }
    verify(reader).dispose();
    assertThatThrownBy(() -> stream.get().read()).isInstanceOf(IOException.class);
    assertThatThrownBy(() -> inspection.recordPolicy(new PngStructurePolicy()))
        .isInstanceOf(IncompleteImageInspection.class);
    assertThatThrownBy(() -> inspection.recordHeader(inspection.header()))
        .isInstanceOf(IncompleteImageInspection.class);
  }

  @Test
  void malformedHeadersDisposeTheReaderAndCloseTheStream() throws Exception {
    var reader = mock(ImageReader.class);
    var stream = configure(reader);
    when(reader.getWidth(0)).thenThrow(new IOException("synthetic malformed header"));
    try (var imageIO = mockStatic(ImageIO.class)) {
      imageIO.when(() -> ImageIO.getImageReaders(any())).thenReturn(List.of(reader).iterator());
      assertThatThrownBy(() -> inspection().apply(new ImageHeaderValidator()))
          .isInstanceOf(ImageInspectionRejected.class)
          .extracting("reason")
          .isEqualTo("INVALID_IMAGE_STRUCTURE");
    }
    verify(reader).dispose();
    assertThatThrownBy(() -> stream.get().read()).isInstanceOf(IOException.class);
  }

  @Test
  void mismatchedFormatIsRejectedAfterClosingResources() throws Exception {
    var reader = mock(ImageReader.class);
    var stream = configure(reader);
    when(reader.getFormatName()).thenReturn("jpeg");
    try (var imageIO = mockStatic(ImageIO.class)) {
      imageIO.when(() -> ImageIO.getImageReaders(any())).thenReturn(List.of(reader).iterator());
      assertThatThrownBy(() -> inspection().apply(new ImageHeaderValidator()))
          .isInstanceOf(ImageInspectionRejected.class)
          .extracting("reason")
          .isEqualTo("INVALID_IMAGE_STRUCTURE");
    }
    verify(reader).dispose();
    assertThatThrownBy(() -> stream.get().read()).isInstanceOf(IOException.class);
  }

  @Test
  void missingReadersRemainTechnical() {
    try (var imageIO = mockStatic(ImageIO.class)) {
      imageIO.when(() -> ImageIO.getImageReaders(any())).thenReturn(Collections.emptyIterator());
      assertThatThrownBy(() -> inspection().apply(new ImageHeaderValidator()))
          .isInstanceOf(ImageReaderUnavailable.class);
    }
  }

  @Test
  void unexpectedReaderFailuresRemainTechnicalAndStillReleaseResources() throws Exception {
    var reader = mock(ImageReader.class);
    var stream = configure(reader);
    var technical = new IllegalStateException("synthetic decoder failure");
    when(reader.getHeight(0)).thenThrow(technical);
    try (var imageIO = mockStatic(ImageIO.class)) {
      imageIO.when(() -> ImageIO.getImageReaders(any())).thenReturn(List.of(reader).iterator());
      assertThatThrownBy(() -> inspection().apply(new ImageHeaderValidator())).isSameAs(technical);
    }
    verify(reader).dispose();
    assertThatThrownBy(() -> stream.get().read()).isInstanceOf(IOException.class);
  }

  private AtomicReference<ImageInputStream> configure(ImageReader reader) throws Exception {
    var stream = new AtomicReference<ImageInputStream>();
    doAnswer(
            call -> {
              stream.set(call.getArgument(0));
              return null;
            })
        .when(reader)
        .setInput(any(), eq(true), eq(true));
    when(reader.getFormatName()).thenReturn("png");
    when(reader.getWidth(0)).thenReturn(4000);
    when(reader.getHeight(0)).thenReturn(2500);
    return stream;
  }
}
