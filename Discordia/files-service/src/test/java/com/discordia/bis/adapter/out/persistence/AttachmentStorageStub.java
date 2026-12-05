package com.discordia.bis.adapter.out.persistence;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import com.google.cloud.storage.StorageOptions;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Google boundary double with live objects, versioned deletes and generation preconditions. */
final class AttachmentStorageStub {
  static final String BUCKET = "message-files";

  private final Map<String, Long> live = new HashMap<>();
  private final Map<BlobId, Version> versions = new HashMap<>();
  private long sequence = 12_345_678_901_234_567L;
  private URI origin;

  void start(URI origin) {
    this.origin = origin;
  }

  Storage client() {
    var storage = mock(Storage.class);
    var options =
        StorageOptions.http()
            .setProjectId("synthetic")
            .setCredentials(
                GoogleCredentials.create(
                    new AccessToken("synthetic-token", Date.from(Instant.now().plusSeconds(3600)))))
            .build();
    when(storage.getOptions()).thenReturn(options);
    when(storage.signUrl(
            any(BlobInfo.class),
            anyLong(),
            any(TimeUnit.class),
            any(Storage.SignUrlOption[].class)))
        .thenAnswer(
            call -> {
              BlobInfo target = call.getArgument(0);
              var query =
                  target.getGeneration() == null ? "" : "?generation=" + target.getGeneration();
              return origin.resolve("/objects/" + target.getName() + query).toURL();
            });
    when(storage.get(any(BlobId.class))).thenAnswer(call -> observe(call.getArgument(0)));
    when(storage.create(
            any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption.class)))
        .thenAnswer(
            call -> {
              BlobInfo target = call.getArgument(0);
              byte[] bytes = call.getArgument(1);
              return create(target, bytes, call.getArgument(2));
            });
    when(storage.delete(any(BlobId.class), any(Storage.BlobSourceOption.class)))
        .thenAnswer(call -> delete(call.getArgument(0), call.getArgument(1)));
    return storage;
  }

  void serve(HttpExchange exchange) throws IOException {
    try (exchange) {
      var key = exchange.getRequestURI().getPath().substring("/objects/".length());
      if ("PUT".equals(exchange.getRequestMethod())) {
        var bytes = exchange.getRequestBody().readAllBytes();
        if (!"0".equals(exchange.getRequestHeaders().getFirst("x-goog-if-generation-match"))
            || bytes.length == 0) {
          exchange.sendResponseHeaders(400, -1);
          return;
        }
        try {
          var result =
              create(
                  BlobInfo.newBuilder(BUCKET, key).build(),
                  bytes,
                  Storage.BlobTargetOption.doesNotExist());
          exchange.getResponseHeaders().set("X-Test-Generation", result.getGeneration().toString());
          exchange.sendResponseHeaders(200, -1);
        } catch (StorageException rejected) {
          exchange.sendResponseHeaders(rejected.getCode(), -1);
        }
        return;
      }
      var query = exchange.getRequestURI().getQuery();
      if (!"GET".equals(exchange.getRequestMethod())
          || query == null
          || !query.startsWith("generation=")) {
        exchange.sendResponseHeaders(501, -1);
        return;
      }
      var version = version(BlobId.of(BUCKET, key, Long.parseLong(query.substring(11))));
      if (version == null) {
        exchange.sendResponseHeaders(404, -1);
      } else {
        exchange.sendResponseHeaders(200, version.bytes().length);
        exchange.getResponseBody().write(version.bytes());
      }
    }
  }

  synchronized Blob observe(BlobId id) {
    if (id.getGeneration() == null) {
      var generation = live.get(id.getName());
      if (generation == null) return null;
      id = BlobId.of(id.getBucket(), id.getName(), generation);
    }
    var version = versions.get(id);
    if (version == null) return null;
    var blob = mock(Blob.class);
    when(blob.getBucket()).thenReturn(id.getBucket());
    when(blob.getName()).thenReturn(id.getName());
    when(blob.getGeneration()).thenReturn(id.getGeneration());
    when(blob.getSize()).thenReturn((long) version.bytes().length);
    when(blob.getContentType()).thenReturn(version.info().getContentType());
    when(blob.getMetadata()).thenReturn(version.info().getMetadata());
    return blob;
  }

  private synchronized Version version(BlobId id) {
    return versions.get(id);
  }

  private synchronized Blob create(
      BlobInfo target, byte[] bytes, Storage.BlobTargetOption condition) {
    var current = live.get(target.getName());
    var required =
        current == null
            ? Storage.BlobTargetOption.doesNotExist()
            : Storage.BlobTargetOption.generationMatch(current);
    if (!required.equals(condition)) throw new StorageException(412, "generation mismatch");
    var id = BlobId.of(target.getBucket(), target.getName(), ++sequence);
    versions.put(id, new Version(target, bytes.clone()));
    live.put(target.getName(), id.getGeneration());
    return observe(id);
  }

  private synchronized boolean delete(BlobId id, Storage.BlobSourceOption condition) {
    if (id.getGeneration() == null
        || !Storage.BlobSourceOption.generationMatch(id.getGeneration()).equals(condition)) {
      throw new StorageException(412, "generation mismatch");
    }
    live.remove(id.getName(), id.getGeneration());
    return versions.remove(id) != null;
  }

  private record Version(BlobInfo info, byte[] bytes) {}
}
