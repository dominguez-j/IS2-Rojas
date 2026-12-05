package com.discordia.bis.support;

import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.*;

/** Datos sintéticos de miniaturas sin credenciales ni integraciones. */
public final class ThumbnailSamples {
  private ThumbnailSamples() {}

  public static ThumbnailJob job() {
    var id = UUID.randomUUID();
    return new ThumbnailJob(
        id,
        UUID.randomUUID(),
        new ObjectVersion("pending-bucket", "pending/" + id, 101),
        new ObjectVersion("validated-bucket", "avatars/" + id, 202),
        false,
        new ThumbnailRecipe(256, 80, 300000),
        ThumbnailState.PENDING,
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }

  /** Miniatura del ícono de un servidor: mismo flujo, otras ubicaciones de origen. */
  public static ThumbnailJob serverIconJob() {
    var id = UUID.randomUUID();
    return new ThumbnailJob(
        id,
        UUID.randomUUID(),
        new ObjectVersion("pending-bucket", "pending/server-icons/" + id, 101),
        new ObjectVersion("validated-bucket", "server-icons/" + id, 202),
        false,
        new ThumbnailRecipe(256, 80, 300000),
        ThumbnailState.PENDING,
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }

  public static ThumbnailContent content() {
    return new ThumbnailContent(ImageSamples.webp(), 1, 1);
  }

  public static ThumbnailOutput output(ThumbnailJob job) {
    return new ThumbnailOutput(
        new ObjectVersion(job.source().bucket(), job.destinationObject(), 303),
        ImageSamples.webp().length,
        1,
        1);
  }
}
