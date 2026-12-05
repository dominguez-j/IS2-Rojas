package com.discordia.bis.domain.policy.image;

import static com.discordia.bis.domain.policy.image.ContainerBytes.unsigned;

import com.discordia.bis.domain.model.valueObject.ImageFormat;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.OptionalInt;

/**
 * Estructura GIF sin descomprimir LZW: cabecera, descriptor lógico, tablas de color, extensiones,
 * imágenes y trailer final. Recorre cada bloque acotado por el tamaño del buffer, así un largo
 * malicioso no lee fuera del archivo ni deja datos después del trailer.
 */
public final class GifStructurePolicy implements ImageFormatPolicy {
  private static final int HEADER = 13;
  private static final int EXTENSION = 0x21;
  private static final int IMAGE = 0x2c;
  private static final int TRAILER = 0x3b;
  private static final int IMAGE_DESCRIPTOR = 10;

  @Override
  public ImageFormat format() {
    return ImageFormat.GIF;
  }

  @Override
  public boolean supports(ByteBuffer bytes) {
    var b = bytes.slice();
    if (b.remaining() < 6) return false;
    byte[] signature = new byte[6];
    b.get(0, signature);
    String text = new String(signature, StandardCharsets.US_ASCII);
    return text.equals("GIF87a") || text.equals("GIF89a");
  }

  @Override
  public boolean isValid(ByteBuffer bytes) {
    return frameCount(bytes).isPresent();
  }

  /**
   * Cuenta las imágenes del GIF recorriendo su estructura. Una animación tiene más de una.
   *
   * @param bytes buffer no nulo; archivo entre posición y límite, que no se modifica
   * @return cantidad de imágenes, o vacío si la estructura no es un GIF válido o no tiene imágenes
   */
  public OptionalInt frameCount(ByteBuffer bytes) {
    if (!supports(bytes)) return OptionalInt.empty();
    var b = bytes.slice();
    if (b.limit() < HEADER) return OptionalInt.empty();
    int width = unsigned(b, 6) | unsigned(b, 7) << 8;
    int height = unsigned(b, 8) | unsigned(b, 9) << 8;
    if (width == 0 || height == 0) return OptionalInt.empty();
    int p = HEADER + colorTableSize(unsigned(b, 10));
    int frames = 0;
    while (p < b.limit()) {
      int block = unsigned(b, p);
      if (block == TRAILER) {
        return frames > 0 && p + 1 == b.limit() ? OptionalInt.of(frames) : OptionalInt.empty();
      }
      if (block == EXTENSION) {
        if (p + 2 > b.limit()) return OptionalInt.empty();
        p = skipSubBlocks(b, p + 2);
      } else if (block == IMAGE) {
        if (p + IMAGE_DESCRIPTOR + 1 > b.limit()) return OptionalInt.empty();
        p += IMAGE_DESCRIPTOR + colorTableSize(unsigned(b, p + 9));
        // Tamaño mínimo de código LZW: GIF admite de 2 a 8 bits.
        if (p >= b.limit() || unsigned(b, p) < 2 || unsigned(b, p) > 8) {
          return OptionalInt.empty();
        }
        p = skipSubBlocks(b, p + 1);
        frames++;
      } else {
        return OptionalInt.empty();
      }
      if (p < 0) return OptionalInt.empty();
    }
    return OptionalInt.empty();
  }

  /** Bytes de la tabla de color que anuncian los flags de un descriptor; 0 si no la trae. */
  private static int colorTableSize(int flags) {
    return (flags & 0x80) == 0 ? 0 : 3 * (1 << ((flags & 0x07) + 1));
  }

  /**
   * Salta una secuencia de sub-bloques terminada en un bloque de largo 0.
   *
   * @return posición siguiente al terminador, o -1 si la secuencia excede el buffer
   */
  private static int skipSubBlocks(ByteBuffer b, int position) {
    int p = position;
    while (p < b.limit()) {
      int size = unsigned(b, p);
      if (size == 0) return p + 1;
      p += size + 1;
    }
    return -1;
  }
}
