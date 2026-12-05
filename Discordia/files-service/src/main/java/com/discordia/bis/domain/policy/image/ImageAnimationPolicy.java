package com.discordia.bis.domain.policy.image;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Detecta animación en contenedores ya validados, sin leer ni decodificar fotogramas. */
public final class ImageAnimationPolicy {
  private ImageAnimationPolicy() {}

  public static boolean isAnimated(ByteBuffer input) {
    var gif = new GifStructurePolicy();
    if (gif.supports(input)) return gif.frameCount(input).orElse(0) > 1;
    var bytes = input.slice();
    if (bytes.remaining() < 12) return false;
    boolean webp = bytes.getInt(0) == 0x52494646 && bytes.getInt(8) == 0x57454250;
    boolean png = bytes.getInt(0) == 0x89504e47;
    if (!webp && !png) return false;
    int position = webp ? 12 : 8;
    while (position <= bytes.limit() - 8) {
      long size =
          Integer.toUnsignedLong(
              bytes
                  .order(webp ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN)
                  .getInt(position + (webp ? 4 : 0)));
      int type = bytes.order(ByteOrder.BIG_ENDIAN).getInt(position + (webp ? 0 : 4));
      if ((webp && (type == 0x414e494d || type == 0x414e4d46)) || (png && type == 0x6163544c))
        return true;
      if (webp
          && type == 0x56503858
          && size >= 10
          && position + 8 < bytes.limit()
          && (bytes.get(position + 8) & 2) != 0) return true;
      long next = position + 8L + size + (webp ? size & 1 : 4);
      if (next > bytes.limit() || next <= position) return false;
      position = (int) next;
    }
    return false;
  }
}
