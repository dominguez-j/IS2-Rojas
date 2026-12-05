package com.discordia.bis.domain.policy.image;

import static com.discordia.bis.domain.policy.image.ContainerBytes.tag;

import com.discordia.bis.domain.model.valueObject.ImageFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;

public final class WebpStructurePolicy implements ImageFormatPolicy {
  private record ChunkRange(int start, int end, boolean frame) {}

  @Override
  public ImageFormat format() {
    return ImageFormat.WEBP;
  }

  @Override
  public boolean supports(ByteBuffer bytes) {
    var b = bytes.slice();
    return b.remaining() >= 12 && tag(b, 0).equals("RIFF") && tag(b, 8).equals("WEBP");
  }

  @Override
  public boolean isValid(ByteBuffer bytes) {
    if (!supports(bytes)) return false;
    var b = bytes.slice().order(ByteOrder.LITTLE_ENDIAN);
    if (Integer.toUnsignedLong(b.getInt(4)) + 8 != b.limit()) return false;
    var ranges = new ArrayDeque<ChunkRange>();
    ranges.add(new ChunkRange(12, b.limit(), false));
    while (!ranges.isEmpty()) {
      if (!validRange(b, ranges.removeFirst(), ranges)) return false;
    }
    return true;
  }

  private static boolean validRange(ByteBuffer b, ChunkRange range, ArrayDeque<ChunkRange> ranges) {
    int p = range.start();
    boolean pixels = false;
    while (p <= range.end() - 8) {
      String type = tag(b, p);
      long n = Integer.toUnsignedLong(b.getInt(p + 4));
      long padded = n + (n & 1);
      if (padded > range.end() - p - 8) return false;
      int start = p + 8;
      switch (type) {
        case "VP8 ", "VP8L" -> {
          if (pixels || n < (type.equals("VP8 ") ? 10 : 5)) return false;
          pixels = true;
        }
        case "ANMF" -> {
          if (range.frame() || n < 16) return false;
          ranges.addLast(new ChunkRange(start + 16, start + (int) n, true));
          pixels = true;
        }
        default -> {
          /* Ancillary chunk: bounds and padding still apply. */
        }
      }
      if ((n & 1) != 0 && b.get(start + (int) n) != 0) return false;
      p = start + (int) padded;
    }
    return pixels && p == range.end();
  }
}
