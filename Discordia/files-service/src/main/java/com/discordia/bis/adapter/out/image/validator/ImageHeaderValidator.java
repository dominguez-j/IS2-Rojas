package com.discordia.bis.adapter.out.image.validator;

import com.discordia.bis.adapter.exception.ImageReaderUnavailable;
import com.discordia.bis.adapter.out.image.model.ImageHeader;
import com.discordia.bis.adapter.out.image.model.ImageInspection;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.model.valueObject.ImageDimensions;
import com.discordia.bis.domain.model.valueObject.ImageFormat;
import com.discordia.bis.domain.policy.Validator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Lee y contrasta cabeceras; todos los recursos ImageIO se cierran dentro de este paso. */
public final class ImageHeaderValidator implements Validator<ImageInspection> {
  @Override
  public void validate(ImageInspection input) {
    ImageHeader header = readHeader(input);
    if (header.format() != input.policy().format()) {
      throw new ImageInspectionRejected("INVALID_IMAGE_STRUCTURE");
    }
    input.recordHeader(header);
  }

  private ImageHeader readHeader(ImageInspection inspection) {
    var buffer = inspection.bytes();
    byte[] bytes = new byte[buffer.remaining()];
    buffer.get(bytes);
    try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) throw new ImageReaderUnavailable();
      var reader = readers.next();
      try {
        reader.setInput(input, true, true);
        String format = reader.getFormatName().toLowerCase(Locale.ROOT);
        String mime =
            format.equals("jpeg") || format.equals("jpg") ? "image/jpeg" : "image/" + format;
        return new ImageHeader(
            ImageFormat.fromContentType(mime)
                .orElseThrow(() -> new ImageInspectionRejected("INVALID_IMAGE_STRUCTURE")),
            new ImageDimensions(reader.getWidth(0), reader.getHeight(0)));
      } finally {
        reader.dispose();
      }
    } catch (IOException | IllegalArgumentException failure) {
      throw new ImageInspectionRejected("INVALID_IMAGE_STRUCTURE");
    }
  }
}
