package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidSourceImage;
import java.nio.ByteBuffer;

public final class SourceImage {
  private final long size;
  private final ByteBuffer bytes;

  public SourceImage(long size, byte[] bytes) {
    if (size < 0 || bytes == null) {
      throw new InvalidSourceImage();
    }
    this.size = size;
    this.bytes = ByteBuffer.wrap(bytes.clone()).asReadOnlyBuffer();
  }

  public long size() {
    return size;
  }

  public ByteBuffer bytes() {
    return bytes.asReadOnlyBuffer();
  }
}
