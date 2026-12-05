package com.discordia.bis.application.model.valueObject;

import java.util.UUID;

/** Identidades durables diferentes para recepción de solicitudes y publicación de resultados. */
public final class DeletionKeys {
  private DeletionKeys() {}

  public static String receipt(UUID eventId) {
    return "deletion:event:" + eventId;
  }

  public static String result(UUID deletionId) {
    return "deletion:" + deletionId;
  }
}
