package com.discordia.bis.domain.policy;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.domain.policy.image.ImageAnimationPolicy;
import com.discordia.bis.domain.policy.image.PngStructurePolicy;
import com.discordia.bis.support.ImageSamples;
import java.nio.*;
import java.util.zip.CRC32;
import org.junit.jupiter.api.Test;

class ImageAnimationPolicyTest {
  @Test
  void detectsApngControlWithoutDecodingFramesAndKeepsStaticFormatsStatic() {
    for (var format : new String[] {"png", "jpeg"})
      assertThat(ImageAnimationPolicy.isAnimated(ByteBuffer.wrap(ImageSamples.image(format))))
          .isFalse();
    assertThat(ImageAnimationPolicy.isAnimated(ByteBuffer.wrap(ImageSamples.webp()))).isFalse();
    var png = ImageSamples.image("png");
    var output = ByteBuffer.allocate(png.length + 20);
    output.put(png, 0, png.length - 12);
    output.putInt(8);
    int chunk = output.position();
    output.putInt(0x6163544c).putInt(1).putInt(0);
    var crc = new CRC32();
    crc.update(output.array(), chunk, 12);
    output.putInt((int) crc.getValue());
    output.put(png, png.length - 12, 12);
    assertThat(new PngStructurePolicy().isValid(ByteBuffer.wrap(output.array()))).isTrue();
    assertThat(ImageAnimationPolicy.isAnimated(ByteBuffer.wrap(output.array()))).isTrue();
  }

  @Test
  void detectsWebpAnimationHeaderAndBoundsMalformedChunkLengths() {
    var bytes = new byte[30];
    var buffer = ByteBuffer.wrap(bytes);
    buffer.putInt(0x52494646).order(ByteOrder.LITTLE_ENDIAN).putInt(22);
    buffer.order(ByteOrder.BIG_ENDIAN).putInt(0x57454250).putInt(0x56503858);
    buffer.order(ByteOrder.LITTLE_ENDIAN).putInt(10).put((byte) 2);
    assertThat(ImageAnimationPolicy.isAnimated(ByteBuffer.wrap(bytes))).isTrue();
    buffer.putInt(16, Integer.MAX_VALUE);
    buffer.put(20, (byte) 0);
    assertThat(ImageAnimationPolicy.isAnimated(ByteBuffer.wrap(bytes))).isFalse();
    assertThat(ImageAnimationPolicy.isAnimated(ByteBuffer.wrap(new byte[0]))).isFalse();
  }
}
