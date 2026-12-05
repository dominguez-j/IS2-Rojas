package com.discordia.user.adapter.out.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/** Almacenamiento local de avatares para desarrollo; no se usa en producción. */
public final class LocalAvatarStorage {
  private final Path root;

  public LocalAvatarStorage(Path root) {
    this.root = root.toAbsolutePath().normalize();
  }

  public void savePending(UUID uploadId, byte[] bytes, String contentType) {
    write(Path.of("pending", uploadId.toString()), bytes, contentType);
  }

  public void saveValidated(UUID uploadId, byte[] bytes, String contentType) {
    write(Path.of("avatars", uploadId.toString()), bytes, contentType);
  }

  public void saveThumbnail(UUID uploadId, byte[] bytes, String contentType) {
    write(Path.of("thumbnails", uploadId.toString() + ".webp"), bytes, contentType);
  }

  public Optional<LocalFile> readValidated(UUID uploadId) {
    return read(Path.of("avatars", uploadId.toString()));
  }

  public Optional<LocalFile> readThumbnail(UUID uploadId) {
    return read(Path.of("thumbnails", uploadId.toString() + ".webp"));
  }

  private void write(Path relative, byte[] bytes, String contentType) {
    try {
      var target = root.resolve(relative).normalize();
      if (!target.startsWith(root)) throw new IllegalArgumentException("Invalid local avatar path");
      Files.createDirectories(target.getParent());
      Files.write(target, bytes);
      Files.writeString(Path.of(target + ".type"), contentType, StandardCharsets.UTF_8);
    } catch (IOException failure) {
      throw new LocalAvatarStorageException(failure);
    }
  }

  private Optional<LocalFile> read(Path relative) {
    try {
      var target = root.resolve(relative).normalize();
      if (!target.startsWith(root) || !Files.isRegularFile(target)) return Optional.empty();
      var type = Path.of(target + ".type");
      var contentType =
          Files.isRegularFile(type)
              ? Files.readString(type, StandardCharsets.UTF_8).strip()
              : "application/octet-stream";
      return Optional.of(new LocalFile(Files.readAllBytes(target), contentType));
    } catch (IOException failure) {
      throw new LocalAvatarStorageException(failure);
    }
  }

  public record LocalFile(byte[] bytes, String contentType) {}

  public static final class LocalAvatarStorageException extends RuntimeException {
    public LocalAvatarStorageException(Throwable cause) {
      super("Local avatar storage failed", cause);
    }
  }
}
