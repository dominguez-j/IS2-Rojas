package com.discordia.bis.domain.policy.image;

import static com.discordia.bis.domain.policy.image.ContainerBytes.tag;

import com.discordia.bis.domain.model.valueObject.ImageFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;

public final class PngStructurePolicy implements ImageFormatPolicy {
  @Override
  public ImageFormat format() {
    return ImageFormat.PNG;
  }

  @Override
  public boolean supports(ByteBuffer bytes) {
    var b = bytes.slice().order(ByteOrder.BIG_ENDIAN);
    return b.remaining() >= 8 && b.getLong(0) == 0x89504e470d0a1a0aL;
  }

  @Override
  public boolean isValid(ByteBuffer bytes) {
    if (!supports(bytes)) return false;
    var b = bytes.slice().order(ByteOrder.BIG_ENDIAN);
    int p = 8;
    boolean data = false;
    boolean dataEnded = false;
    while (p <= b.limit() - 12) {
      long length = Integer.toUnsignedLong(b.getInt(p));
      if (length > b.limit() - p - 12) {
        return false;
      }
      int n = (int) length;
      String type = tag(b, p + 4);
      if (!type.matches("[A-Za-z]{4}")
          || (p == 8 && (!type.equals("IHDR") || n != 13))
          || (p > 8 && type.equals("IHDR"))) {
        return false;
      }
      var crc = new CRC32();
      crc.update(b.slice(p + 4, n + 4));
      if (crc.getValue() != Integer.toUnsignedLong(b.getInt(p + n + 8))) {
        return false;
      }
      if (type.equals("IDAT")) {
        if (dataEnded) {
          return false;
        }
        data = true;
      } else if (data) {
        dataEnded = true;
      }
      p += n + 12;
      if (type.equals("IEND")) {
        return data && n == 0 && p == b.limit();
      }
    }
    return false;
  }
}
