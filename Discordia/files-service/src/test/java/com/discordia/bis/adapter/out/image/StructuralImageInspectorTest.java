package com.discordia.bis.adapter.out.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.domain.policy.factory.ImageFormatPolicyFactoryImpl;
import com.discordia.bis.domain.policy.image.JpegStructurePolicy;
import com.discordia.bis.domain.policy.image.PngStructurePolicy;
import com.discordia.bis.domain.policy.image.WebpStructurePolicy;
import com.discordia.bis.support.ImageSamples;
import com.discordia.bis.support.TestVaults;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.UUID;
import java.util.zip.CRC32;
import org.junit.jupiter.api.Test;

class StructuralImageInspectorTest {
  @Test
  void enforcesDimensionsAndPixelLimitsFromHeadersOfEveryAcceptedFormat() {
    for (String format : new String[] {"png", "jpeg", "webp"}) {
      for (int[] dimensions : new int[][] {{8192, 1}, {1, 8192}, {4000, 2500}}) {
        byte[] image = dimensions(format, dimensions[0], dimensions[1]);
        assertThat(
                inspector
                    .inspect(new SourceImage(image.length, image), UploadKind.AVATAR)
                    .isApproved())
            .as("%s %sx%s", format, dimensions[0], dimensions[1])
            .isTrue();
      }
      for (int[] dimensions : new int[][] {{8193, 1}, {1, 8193}, {8193, 8193}}) {
        byte[] image = dimensions(format, dimensions[0], dimensions[1]);
        assertThat(
                inspector
                    .inspect(new SourceImage(image.length, image), UploadKind.AVATAR)
                    .getReason())
            .as(format)
            .contains("DIMENSIONS_OUT_OF_RANGE");
      }
      byte[] image = dimensions(format, 4001, 2500);
      assertThat(
              inspector
                  .inspect(new SourceImage(image.length, image), UploadKind.AVATAR)
                  .getReason())
          .as(format)
          .contains("PIXEL_COUNT_OUT_OF_RANGE");
    }
  }

  @Test
  void usesCustomLimitsInsteadOfHardCodedDefaults() {
    var config = TestVaults.config("pending", "validated");
    when(config.validationMaxDimension()).thenReturn(8);
    when(config.validationMaxPixels()).thenReturn(12L);
    var custom = new StructuralImageInspector(config);
    byte[] accepted = dimensions("png", 4, 3);
    assertThat(
            custom
                .inspect(new SourceImage(accepted.length, accepted), UploadKind.AVATAR)
                .isApproved())
        .isTrue();
    byte[] area = dimensions("png", 4, 4);
    assertThat(custom.inspect(new SourceImage(area.length, area), UploadKind.AVATAR).getReason())
        .contains("PIXEL_COUNT_OUT_OF_RANGE");
    byte[] width = dimensions("png", 9, 1);
    assertThat(custom.inspect(new SourceImage(width.length, width), UploadKind.AVATAR).getReason())
        .contains("DIMENSIONS_OUT_OF_RANGE");
  }

  private byte[] dimensions(String format, int width, int height) {
    byte[] image = format.equals("webp") ? ImageSamples.webp() : ImageSamples.image(format);
    var buffer = ByteBuffer.wrap(image);
    if (format.equals("png")) {
      buffer.putInt(16, width).putInt(20, height);
      var crc = new CRC32();
      crc.update(image, 12, 17);
      buffer.putInt(29, (int) crc.getValue());
    } else if (format.equals("jpeg")) {
      for (int p = 0; p < image.length - 9; p++) {
        if ((image[p] & 255) == 255 && (image[p + 1] & 255) == 192) {
          buffer.putShort(p + 5, (short) height).putShort(p + 7, (short) width);
          return image;
        }
      }
      throw new AssertionError("JPEG fixture lacks SOF0");
    } else {
      buffer
          .order(ByteOrder.LITTLE_ENDIAN)
          .putShort(26, (short) width)
          .putShort(28, (short) height);
    }
    return image;
  }

  private final StructuralImageInspector inspector =
      new StructuralImageInspector(TestVaults.config("pending", "validated"));

  @Test
  void detectsRealPngJpegAndWebpWithoutTrustingExtensionsOrMime() {
    for (String format : new String[] {"png", "jpeg", "webp"}) {
      byte[] bytes = format.equals("webp") ? ImageSamples.webp() : ImageSamples.image(format);
      var result = inspector.inspect(new SourceImage(bytes.length, bytes), UploadKind.AVATAR);
      assertThat(result.isApproved()).as(format).isTrue();
      assertThat(result.getContentType()).contains("image/" + format);
      assertThat(result.getReason()).isEmpty();
    }
  }

  @Test
  void rejectsEmptyOversizedAndUnacceptedImages() {
    assertThat(inspector.inspect(new SourceImage(0, new byte[0]), UploadKind.AVATAR).getReason())
        .contains("SIZE_OUT_OF_RANGE");
    assertThat(
            inspector
                .inspect(new SourceImage(5_000_001, new byte[0]), UploadKind.AVATAR)
                .isApproved())
        .isFalse();
    var gif = ImageSamples.image("gif");
    assertThat(inspector.inspect(new SourceImage(gif.length, gif), UploadKind.AVATAR).getReason())
        .contains("INVALID_IMAGE_FORMAT");
    assertThatThrownBy(() -> inspector.inspect(new SourceImage(10, new byte[2]), UploadKind.AVATAR))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void detectsTruncationTrailingDataAndCorruptPngCrc() {
    for (byte[] image :
        new byte[][] {ImageSamples.image("png"), ImageSamples.image("jpeg"), ImageSamples.webp()}) {
      for (int length = 0; length < image.length; length++) {
        int cutoff = length;
        assertThat(
                new ImageFormatPolicyFactoryImpl(
                        java.util.List.of(
                            new PngStructurePolicy(),
                            new JpegStructurePolicy(),
                            new WebpStructurePolicy()))
                    .create(ByteBuffer.wrap(Arrays.copyOf(image, length)))
                    .filter(
                        policy -> policy.isValid(ByteBuffer.wrap(Arrays.copyOf(image, cutoff)))))
            .isEmpty();
      }
      var trailing = Arrays.copyOf(image, image.length + 1);
      assertThat(
              inspector
                  .inspect(new SourceImage(trailing.length, trailing), UploadKind.AVATAR)
                  .isApproved())
          .isFalse();
    }
    byte[] png = ImageSamples.image("png");
    png[20] ^= 1;
    assertThat(inspector.inspect(new SourceImage(png.length, png), UploadKind.AVATAR).isApproved())
        .isFalse();
  }

  @Test
  void acceptsExactlyFiveMillionBytesAndRejectsHugeDimensionsWithoutAllocatingPixels() {
    byte[] original = ImageSamples.image("png");
    int extra = (int) UploadKind.AVATAR.getMaxBytes() - original.length;
    ByteBuffer padded = ByteBuffer.allocate((int) UploadKind.AVATAR.getMaxBytes());
    padded.put(original, 0, original.length - 12);
    padded.putInt(extra - 12);
    int crcStart = padded.position();
    padded.put(new byte[] {'t', 'E', 'X', 't'});
    byte[] comment = new byte[extra - 12];
    Arrays.fill(comment, (byte) 'a');
    comment[1] = 0;
    padded.put(comment);
    var crc = new CRC32();
    crc.update(padded.slice(crcStart, extra - 8));
    padded.putInt((int) crc.getValue());
    padded.put(original, original.length - 12, 12);
    assertThat(
            inspector
                .inspect(new SourceImage(padded.capacity(), padded.array()), UploadKind.AVATAR)
                .isApproved())
        .isTrue();

    byte[] huge = original.clone();
    ByteBuffer.wrap(huge).putInt(16, 1_000_000).putInt(20, 1_000_000);
    crc.reset();
    crc.update(huge, 12, 17);
    ByteBuffer.wrap(huge).putInt(29, (int) crc.getValue());
    assertThat(inspector.inspect(new SourceImage(huge.length, huge), UploadKind.AVATAR).getReason())
        .contains("DIMENSIONS_OUT_OF_RANGE");
  }

  @Test
  void rejectsInvalidDimensionsAndRiffChunkBounds() {
    byte[] png = ImageSamples.image("png");
    ByteBuffer.wrap(png).putInt(16, 0);
    var crc = new CRC32();
    crc.update(png, 12, 17);
    ByteBuffer.wrap(png).putInt(29, (int) crc.getValue());
    assertThat(inspector.inspect(new SourceImage(png.length, png), UploadKind.AVATAR).isApproved())
        .isFalse();
    byte[] webp = ImageSamples.webp();
    ByteBuffer.wrap(webp).order(ByteOrder.LITTLE_ENDIAN).putInt(16, Integer.MAX_VALUE);
    assertThat(
            inspector.inspect(new SourceImage(webp.length, webp), UploadKind.AVATAR).isApproved())
        .isFalse();
  }

  @Test
  void modelsProtectReferencesDecisionsAndImmutableBytes() {
    UUID id = UUID.randomUUID();
    var source = new ObjectVersion("pending-bucket", "pending/" + id, 1);
    var upload = new ImageUpload(id, source);
    upload.requireDestination(
        new ObjectVersion("validated-bucket", "avatars/" + id, 2), "validated-bucket");
    assertThatThrownBy(() -> upload.requireDestination(source, "validated-bucket"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ImageUpload(UUID.randomUUID(), source))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ObjectVersion("", "key", 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ImageValidation.approved(UploadKind.AVATAR, "image/gif", 2))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ImageValidation.rejected("", 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SourceImage(-1, new byte[0]))
        .isInstanceOf(IllegalArgumentException.class);
    byte[] original = {1};
    var bytes = new SourceImage(1, original);
    original[0] = 2;
    assertThat(bytes.bytes().get()).isEqualTo((byte) 1);
    assertThat(bytes.bytes().isReadOnly()).isTrue();
  }

  @Test
  void emojisAcceptGifAndRejectJpegWhileAvatarsKeepTheirFormats() {
    var gif = ImageSamples.image("gif");
    var jpeg = ImageSamples.image("jpeg");

    var emoji = inspector.inspect(new SourceImage(gif.length, gif), UploadKind.EMOJI);
    assertThat(emoji.isApproved()).isTrue();
    assertThat(emoji.getContentType()).contains("image/gif");
    assertThat(inspector.inspect(new SourceImage(jpeg.length, jpeg), UploadKind.EMOJI).getReason())
        .contains("INVALID_IMAGE_FORMAT");
    assertThat(inspector.inspect(new SourceImage(gif.length, gif), UploadKind.AVATAR).getReason())
        .contains("INVALID_IMAGE_FORMAT");
  }

  @Test
  void emojisUseTheirOwnSizeLimit() {
    long overAvatar = 5_000_001;
    long overEmoji = 5L * 1024 * 1024 + 1;

    assertThat(
            inspector
                .inspect(new SourceImage(overAvatar, new byte[0]), UploadKind.AVATAR)
                .getReason())
        .contains("SIZE_OUT_OF_RANGE");
    assertThat(
            inspector
                .inspect(new SourceImage(overEmoji, new byte[0]), UploadKind.EMOJI)
                .getReason())
        .contains("SIZE_OUT_OF_RANGE");
  }
}
