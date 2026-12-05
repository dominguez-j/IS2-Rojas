package com.discordia.bis.adapter.out.image;

import com.discordia.bis.application.exception.ThumbnailRejected;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.domain.policy.image.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Component;

/** Inspecciona el derivado comprimido sin decodificar raster ni crear archivos temporales. */
@Component
public final class StaticThumbnailInspector {
  public ThumbnailContent inspect(byte[] bytes, ThumbnailRecipe recipe) {
    if (bytes.length > recipe.maxBytes()) throw new ThumbnailRejected("OUTPUT_TOO_LARGE");
    var buffer = ByteBuffer.wrap(bytes);
    if (!new WebpStructurePolicy().isValid(buffer) || ImageAnimationPolicy.isAnimated(buffer))
      throw new ThumbnailRejected("INVALID_OUTPUT");
    try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) throw new IllegalStateException("WebP reader unavailable");
      var reader = readers.next();
      try {
        reader.setInput(input, true, true);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if (width < 1
            || height < 1
            || width > recipe.maxDimension()
            || height > recipe.maxDimension())
          throw new ThumbnailRejected("INVALID_OUTPUT_DIMENSIONS");
        return new ThumbnailContent(bytes, width, height);
      } finally {
        reader.dispose();
      }
    } catch (IOException | IllegalArgumentException invalid) {
      throw new ThumbnailRejected("INVALID_OUTPUT");
    }
  }
}
