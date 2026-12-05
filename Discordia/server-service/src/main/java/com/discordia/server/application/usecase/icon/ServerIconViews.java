package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.out.ServerIconImageStoragePort;
import com.discordia.server.application.result.icon.ServerIconView;
import com.discordia.server.domain.model.ServerIconUpload;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Firma las URLs de lectura de un ícono vigente. */
@Component
public class ServerIconViews {

  private final ServerIconImageStoragePort storage;

  public ServerIconViews(ServerIconImageStoragePort storage) {
    this.storage = storage;
  }

  /** Original y, si está, la miniatura: para la vista del servidor. */
  public ServerIconView full(ServerIconUpload icon) {
    var image = storage.readUrl(icon.imageObject());
    if (!icon.hasThumbnail()) {
      return view(icon, image.url(), null, image.expiresAt());
    }
    var thumbnail = storage.readUrl(icon.thumbnailObject());
    return view(
        icon, image.url(), thumbnail.url(), earliest(image.expiresAt(), thumbnail.expiresAt()));
  }

  /**
   * Solo la miniatura, o el original mientras no haya: para listas, donde firmar ambas duplicaría
   * las firmas sin que la lista muestre el original.
   */
  public ServerIconView compact(ServerIconUpload icon) {
    if (!icon.hasThumbnail()) {
      var image = storage.readUrl(icon.imageObject());
      return view(icon, image.url(), null, image.expiresAt());
    }
    var thumbnail = storage.readUrl(icon.thumbnailObject());
    return view(icon, null, thumbnail.url(), thumbnail.expiresAt());
  }

  private static ServerIconView view(
      ServerIconUpload icon, String imageUrl, String thumbnailUrl, Instant expiresAt) {
    return new ServerIconView(
        icon.serverId(), icon.uploadId(), imageUrl, thumbnailUrl, icon.crop(), expiresAt);
  }

  private static Instant earliest(Instant a, Instant b) {
    return a.isBefore(b) ? a : b;
  }
}
