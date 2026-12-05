package com.discordia.bis.domain.policy.image;

import com.discordia.bis.domain.exception.InvalidImageApproval;
import com.discordia.bis.domain.exception.InvalidImageUpload;
import com.discordia.bis.domain.model.valueObject.ImageFormat;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.UUID;

public final class ImagePolicy {
  private ImagePolicy() {}

  public static void requireApproved(UploadKind kind, String format, long size) {
    if (kind == null
        || !kind.acceptsSize(size)
        || !kind.accepts(ImageFormat.fromContentType(format).orElse(null))) {
      throw new InvalidImageApproval();
    }
  }

  public static UploadKind requireUpload(UUID id, ObjectVersion source) {
    if (id == null || source == null) throw new InvalidImageUpload();
    var kind = UploadKind.ofPendingObject(source.object()).orElseThrow(InvalidImageUpload::new);
    if (!kind.uploadIdOf(source.object()).orElseThrow().equals(id)) throw new InvalidImageUpload();
    return kind;
  }
}
