package com.discordia.bis.domain.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.domain.model.valueObject.ImageFormat;
import com.discordia.bis.domain.policy.factory.ImageFormatPolicyFactoryImpl;
import com.discordia.bis.domain.policy.image.GifStructurePolicy;
import com.discordia.bis.domain.policy.image.JpegStructurePolicy;
import com.discordia.bis.domain.policy.image.PngStructurePolicy;
import com.discordia.bis.domain.policy.image.WebpStructurePolicy;
import com.discordia.bis.support.ImageSamples;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImageFormatPolicyFactoryTest {
  private final ImageFormatPolicyFactoryImpl factory =
      new ImageFormatPolicyFactoryImpl(
          List.of(
              new PngStructurePolicy(),
              new JpegStructurePolicy(),
              new WebpStructurePolicy(),
              new GifStructurePolicy()));

  @Test
  void selectsStrategiesWithoutChangingTheInputAndRejectsUnknownFormats() {
    for (var format : ImageFormat.values()) {
      byte[] content =
          format == ImageFormat.WEBP
              ? ImageSamples.webp()
              : ImageSamples.image(format.name().toLowerCase(java.util.Locale.ROOT));
      var buffer = ByteBuffer.wrap(content).asReadOnlyBuffer();
      var policy = factory.create(buffer).orElseThrow();
      assertThat(policy.format()).isEqualTo(format);
      assertThat(policy.isValid(buffer)).isTrue();
      assertThat(buffer.position()).isZero();
      assertThat(ImageFormat.fromContentType(format.getContentType())).contains(format);
    }
    assertThat(factory.create(ByteBuffer.wrap(ImageSamples.image("bmp")))).isEmpty();
    assertThat(ImageFormat.fromContentType("image/bmp")).isEmpty();
    assertThat(ImageFormat.fromContentType(null)).isEmpty();
    assertThat(new PngStructurePolicy().isValid(ByteBuffer.allocate(0))).isFalse();
    assertThat(new JpegStructurePolicy().isValid(ByteBuffer.allocate(0))).isFalse();
    assertThat(new WebpStructurePolicy().isValid(ByteBuffer.allocate(0))).isFalse();
    assertThat(new GifStructurePolicy().isValid(ByteBuffer.allocate(0))).isFalse();
  }

  @Test
  void iteratesMultipleWebpFramesAndRejectsNestedFramesAndInvalidPadding() {
    var pixels = Arrays.copyOfRange(ImageSamples.webp(), 12, ImageSamples.webp().length);
    var frame = chunk("ANMF", concatenate(new byte[16], pixels));
    var policy = new WebpStructurePolicy();
    assertThat(policy.isValid(container(concatenate(frame, frame)))).isTrue();
    assertThat(policy.isValid(container(chunk("ANMF", concatenate(new byte[16], frame)))))
        .isFalse();
    assertThat(policy.isValid(container(chunk("ANMF", new byte[15])))).isFalse();
    assertThat(policy.isValid(container(chunk("ANMF", new byte[16])))).isFalse();
    assertThat(policy.isValid(container(concatenate(pixels, pixels)))).isFalse();
    var odd = chunk("EXIF", new byte[1]);
    odd[odd.length - 1] = 1;
    assertThat(policy.isValid(container(concatenate(odd, pixels)))).isFalse();
    assertThat(policy.isValid(container(chunk("VP8L", new byte[5])))).isTrue();
    assertThat(policy.isValid(container(chunk("VP8L", new byte[4])))).isFalse();
  }

  private static ByteBuffer container(byte[] content) {
    var bytes = ByteBuffer.allocate(12 + content.length).order(ByteOrder.LITTLE_ENDIAN);
    bytes
        .put("RIFF".getBytes(StandardCharsets.US_ASCII))
        .putInt(content.length + 4)
        .put("WEBP".getBytes(StandardCharsets.US_ASCII))
        .put(content)
        .flip();
    return bytes;
  }

  private static byte[] chunk(String tag, byte[] content) {
    return ByteBuffer.allocate(8 + content.length + (content.length & 1))
        .order(ByteOrder.LITTLE_ENDIAN)
        .put(tag.getBytes(StandardCharsets.US_ASCII))
        .putInt(content.length)
        .put(content)
        .array();
  }

  private static byte[] concatenate(byte[] first, byte[] second) {
    var output = new ByteArrayOutputStream();
    output.writeBytes(first);
    output.writeBytes(second);
    return output.toByteArray();
  }
}
