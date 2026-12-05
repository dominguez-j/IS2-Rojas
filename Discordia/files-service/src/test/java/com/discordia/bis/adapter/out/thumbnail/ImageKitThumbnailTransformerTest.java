package com.discordia.bis.adapter.out.thumbnail;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.exception.ThumbnailProviderFailure;
import com.discordia.bis.adapter.out.image.StaticThumbnailInspector;
import com.discordia.bis.application.exception.ThumbnailRejected;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.support.*;
import com.sun.net.httpserver.HttpServer;
import io.imagekit.lib.Helper;
import java.net.*;
import java.net.http.HttpClient;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;

class ImageKitThumbnailTransformerTest {
  HttpServer server;
  HttpClient client;
  ScheduledExecutorService deadlines;
  ConfigVault config;
  ThumbnailSourceSigner signer;
  ImageKitThumbnailTransformer transformer;
  AtomicInteger requests;

  @BeforeEach
  void setup() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    client = HttpClient.newHttpClient();
    deadlines = Executors.newSingleThreadScheduledExecutor();
    config = mock(ConfigVault.class);
    when(config.thumbnailEndpoint())
        .thenReturn("http://127.0.0.1:" + server.getAddress().getPort() + "/account/bis-tn");
    when(config.thumbnailHttpTimeout()).thenReturn(Duration.ofSeconds(2));
    when(config.thumbnailSignedUrlTtl()).thenReturn(Duration.ofMinutes(10));
    signer = mock(ThumbnailSourceSigner.class);
    when(signer.sign(any()))
        .thenReturn(
            URI.create(
                "https://storage.googleapis.com/validated-bucket/avatars/synthetic?generation=202&x-goog-signature=synthetic"));
    transformer =
        new ImageKitThumbnailTransformer(
            Helper.create("synthetic-key"),
            signer,
            client,
            deadlines,
            new StaticThumbnailInspector(),
            config);
    requests = new AtomicInteger();
  }

  @AfterEach
  void close() {
    server.stop(0);
    client.close();
    deadlines.shutdownNow();
  }

  void response(int status, String mime, byte[] bytes) {
    server.createContext(
        "/",
        exchange -> {
          requests.incrementAndGet();
          exchange.getResponseHeaders().add("Content-Type", mime);
          exchange.sendResponseHeaders(status, 0);
          try (var body = exchange.getResponseBody()) {
            body.write(bytes);
          }
        });
    server.start();
  }

  @Test
  void downloadsChunkedStaticWebpAndSignsSourceQueryWithoutExposingIt() {
    response(200, "image/webp", ImageSamples.webp());
    var job = ThumbnailSamples.job();
    var result = transformer.transform(job);
    assertThat(result.width()).isEqualTo(1);
    assertThat(result.height()).isEqualTo(1);
    assertThat(requests.get()).isEqualTo(1);
    var url =
        transformer.buildUrl(
            job,
            URI.create(
                "https://storage.googleapis.com/validated/avatars/id?generation=202&x-goog-signature=synthetic"));
    assertThat(url.getRawPath())
        .endsWith("/https://storage.googleapis.com/validated/avatars/id/ik-thumbnail.jpg");
    assertThat(url.getRawQuery())
        .contains(
            "generation=202",
            "x-goog-signature=synthetic",
            "rt-auto",
            "c-at_max",
            "f-webp",
            "q-80",
            "ik-s=");
    var animated =
        transformer.buildUrl(
            job.toBuilder().animated(true).build(),
            URI.create(
                "https://storage.googleapis.com/validated/avatars/id?generation=202&x-goog-signature=synthetic"));
    assertThat(animated.getRawPath()).endsWith("/avatars/id/ik-thumbnail.jpg");
    assertThat(animated.getRawQuery()).contains("generation=202", "x-goog-signature=synthetic");
  }

  @Test
  void chunkedOversizeStopsAtBudgetAndDoesNotRetry() {
    response(200, "image/webp", new byte[400000]);
    assertThatThrownBy(() -> transformer.transform(ThumbnailSamples.job()))
        .isInstanceOf(ThumbnailRejected.class)
        .extracting("reason")
        .isEqualTo("OUTPUT_TOO_LARGE");
    assertThat(requests.get()).isEqualTo(1);
  }

  @Test
  void exactCompressedBudgetIsAcceptedWithoutDecodingPixels() {
    byte[] small = ImageSamples.webp();
    byte[] large = new byte[300000];
    System.arraycopy(small, 0, large, 0, small.length);
    var buffer = ByteBuffer.wrap(large).order(ByteOrder.LITTLE_ENDIAN);
    buffer.putInt(4, large.length - 8);
    buffer.position(small.length);
    buffer.put("JUNK".getBytes(StandardCharsets.US_ASCII));
    buffer.putInt(large.length - small.length - 8);
    response(200, "image/webp", large);
    assertThat(transformer.transform(ThumbnailSamples.job()).bytes()).hasSize(300000);
  }

  @Test
  void providerFailureAndRedirectAreTechnicalWithoutImplicitApplicationRetries() {
    response(503, "text/html", "synthetic".getBytes(StandardCharsets.UTF_8));
    assertThatThrownBy(() -> transformer.transform(ThumbnailSamples.job()))
        .isInstanceOfSatisfying(
            ThumbnailProviderFailure.class,
            failure -> {
              assertThat(failure.getDiagnosticCode()).isEqualTo("HTTP_STATUS");
              assertThat(failure.getStatusCode()).isEqualTo(503);
            });
    assertThat(requests.get()).isEqualTo(1);
  }

  @Test
  void rejectsHtmlAndMalformedOrAnimatedOutput() {
    response(200, "text/html", "not an image".getBytes(StandardCharsets.UTF_8));
    assertThatThrownBy(() -> transformer.transform(ThumbnailSamples.job()))
        .isInstanceOf(ThumbnailRejected.class);
    var inspector = new StaticThumbnailInspector();
    var job = ThumbnailSamples.job();
    assertThatThrownBy(() -> inspector.inspect(new byte[0], job.recipe()))
        .isInstanceOf(ThumbnailRejected.class);
    var animated = ImageSamples.webp();
    ByteBuffer.wrap(animated).order(ByteOrder.LITTLE_ENDIAN).putInt(12, 0x4d494e41);
    assertThatThrownBy(() -> inspector.inspect(animated, job.recipe()))
        .isInstanceOf(ThumbnailRejected.class);
  }
}
