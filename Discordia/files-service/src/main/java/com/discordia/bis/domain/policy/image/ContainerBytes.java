package com.discordia.bis.domain.policy.image;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

final class ContainerBytes {
  private ContainerBytes() {}

  static int unsigned(ByteBuffer bytes, int position) {
    return Byte.toUnsignedInt(bytes.get(position));
  }

  static String tag(ByteBuffer bytes, int position) {
    byte[] four = new byte[4];
    bytes.get(position, four);
    return new String(four, StandardCharsets.US_ASCII);
  }
}
