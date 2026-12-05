package com.discordia.server.application.usecase.icon;

import com.discordia.server.domain.model.IconCrop;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerIconUpload;
import com.discordia.server.domain.model.ServerIconUploadRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

/** Servidor e intentos de ícono de ejemplo compartidos por los tests de íconos. */
final class IconTestFixtures {

  static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  static final String OWNER = "mateo";
  static final String MEMBER = "pedro";
  static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
  static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  static final IconCrop CROP = new IconCrop(512, 512, null, null, null);

  private IconTestFixtures() {}

  static Server server() {
    return new Server(SERVER_ID, "server", null, OWNER, null, NOW, OWNER, NOW, OWNER, null, null);
  }

  static ServerIconUpload pending(Instant createdAt) {
    return ServerIconUpload.pending(
        UUID.randomUUID(),
        SERVER_ID,
        new ServerIconUploadRequest("image/png", 10),
        CROP,
        OWNER,
        createdAt,
        createdAt.plusSeconds(600));
  }

  static ServerIconUpload current(Instant createdAt) {
    var upload = pending(createdAt);
    return upload.approveAndSelect("server-icons/" + upload.uploadId(), "image/png", 10);
  }
}
