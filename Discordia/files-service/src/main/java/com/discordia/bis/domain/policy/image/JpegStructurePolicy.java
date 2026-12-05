package com.discordia.bis.domain.policy.image;

import static com.discordia.bis.domain.policy.image.ContainerBytes.unsigned;

import com.discordia.bis.domain.model.valueObject.ImageFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class JpegStructurePolicy implements ImageFormatPolicy {
  @Override
  public ImageFormat format() {
    return ImageFormat.JPEG;
  }

  @Override
  public boolean supports(ByteBuffer bytes) {
    var b = bytes.slice();
    return b.remaining() >= 2 && unsigned(b, 0) == 255 && unsigned(b, 1) == 216;
  }

  @Override
  public boolean isValid(ByteBuffer bytes) {
    if (!supports(bytes)) return false;
    var b = bytes.slice().order(ByteOrder.BIG_ENDIAN);
    int p = 2;
    boolean frame = false;
    boolean scan = false;
    while (p < b.limit()) {
      if (unsigned(b, p++) != 255) {
        return false;
      }
      while (p < b.limit() && unsigned(b, p) == 255) {
        p++;
      }
      if (p == b.limit()) {
        return false;
      }
      int marker = unsigned(b, p++);
      if (marker == 217) {
        return frame && scan && p == b.limit();
      }
      if (marker == 0 || marker == 216 || (marker >= 208 && marker <= 215)) {
        return false;
      }
      if (marker == 1) {
        continue;
      }
      if (p > b.limit() - 2) {
        return false;
      }
      int n = Short.toUnsignedInt(b.getShort(p));
      if (n < 2 || n > b.limit() - p) {
        return false;
      }
      if (marker >= 192 && marker <= 207 && marker != 196 && marker != 200 && marker != 204) {
        if (n < 8) {
          return false;
        }
        frame = true;
      }
      p += n;
      if (marker == 218) {
        if (!frame || n < 6) {
          return false;
        }
        scan = true;
        while (p < b.limit()) {
          if (unsigned(b, p) != 255) {
            p++;
          } else if (p + 1 < b.limit()
              && (unsigned(b, p + 1) == 0
                  || (unsigned(b, p + 1) >= 208 && unsigned(b, p + 1) <= 215))) {
            p += 2;
          } else {
            break;
          }
        }
      }
    }
    return false;
  }
}
