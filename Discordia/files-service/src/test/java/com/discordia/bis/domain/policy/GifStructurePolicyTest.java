package com.discordia.bis.domain.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.domain.model.valueObject.ImageFormat;
import com.discordia.bis.domain.policy.image.GifStructurePolicy;
import com.discordia.bis.domain.policy.image.ImageAnimationPolicy;
import com.discordia.bis.support.ImageSamples;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.junit.jupiter.api.Test;

class GifStructurePolicyTest {
  private final GifStructurePolicy policy = new GifStructurePolicy();

  @Test
  void acceptsAStaticGifAndReportsItsFormat() {
    var gif = ImageSamples.image("gif");

    assertThat(policy.format()).isEqualTo(ImageFormat.GIF);
    assertThat(policy.supports(ByteBuffer.wrap(gif))).isTrue();
    assertThat(policy.isValid(ByteBuffer.wrap(gif))).isTrue();
    assertThat(policy.frameCount(ByteBuffer.wrap(gif))).hasValue(1);
    assertThat(ImageAnimationPolicy.isAnimated(ByteBuffer.wrap(gif))).isFalse();
  }

  @Test
  void countsEveryFrameOfAnAnimatedGif() throws IOException {
    var gif = animatedGif(3);

    assertThat(policy.isValid(ByteBuffer.wrap(gif))).isTrue();
    assertThat(policy.frameCount(ByteBuffer.wrap(gif))).hasValue(3);
    assertThat(ImageAnimationPolicy.isAnimated(ByteBuffer.wrap(gif))).isTrue();
  }

  @Test
  void rejectsTruncatedFilesAndDataAfterTheTrailer() {
    var gif = ImageSamples.image("gif");

    assertThat(policy.isValid(ByteBuffer.wrap(Arrays.copyOf(gif, gif.length - 1)))).isFalse();
    assertThat(policy.isValid(ByteBuffer.wrap(Arrays.copyOf(gif, gif.length - 5)))).isFalse();
    assertThat(policy.isValid(ByteBuffer.wrap(Arrays.copyOf(gif, gif.length + 1)))).isFalse();
  }

  @Test
  void rejectsGifsWithoutImagesOrWithUnknownBlocks() {
    var header = ImageSamples.image("gif");
    // Cabecera + descriptor lógico sin tabla de color, seguido directamente del trailer.
    byte[] empty = Arrays.copyOf(header, 14);
    empty[10] = 0;
    empty[13] = 0x3b;
    byte[] unknown = Arrays.copyOf(empty, 15);
    unknown[13] = 0x55;
    unknown[14] = 0x3b;

    assertThat(policy.isValid(ByteBuffer.wrap(empty))).isFalse();
    assertThat(policy.isValid(ByteBuffer.wrap(unknown))).isFalse();
  }

  @Test
  void rejectsZeroDimensionsAndOtherSignatures() {
    var gif = ImageSamples.image("gif");
    var zeroWidth = gif.clone();
    zeroWidth[6] = 0;
    zeroWidth[7] = 0;

    assertThat(policy.isValid(ByteBuffer.wrap(zeroWidth))).isFalse();
    assertThat(policy.supports(ByteBuffer.wrap(ImageSamples.image("png")))).isFalse();
    assertThat(policy.supports(ByteBuffer.wrap("GIF90a".getBytes()))).isFalse();
    assertThat(policy.isValid(ByteBuffer.wrap(new byte[0]))).isFalse();
  }

  @Test
  void doesNotMoveTheCallerBuffer() {
    var buffer = ByteBuffer.wrap(ImageSamples.image("gif"));
    int position = buffer.position();
    int limit = buffer.limit();

    policy.frameCount(buffer);

    assertThat(buffer.position()).isEqualTo(position);
    assertThat(buffer.limit()).isEqualTo(limit);
  }

  private static byte[] animatedGif(int frames) throws IOException {
    var writer = ImageIO.getImageWritersByFormatName("gif").next();
    var output = new ByteArrayOutputStream();
    try (var stream = new MemoryCacheImageOutputStream(output)) {
      writer.setOutput(stream);
      writer.prepareWriteSequence(null);
      for (int i = 0; i < frames; i++) {
        var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, i * 0x404040);
        writer.writeToSequence(new IIOImage(image, null, null), null);
      }
      writer.endWriteSequence();
    } finally {
      writer.dispose();
    }
    return output.toByteArray();
  }
}
