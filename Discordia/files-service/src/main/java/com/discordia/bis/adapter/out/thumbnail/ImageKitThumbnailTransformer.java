package com.discordia.bis.adapter.out.thumbnail;

import com.discordia.bis.adapter.exception.ThumbnailProviderFailure;
import com.discordia.bis.adapter.out.image.StaticThumbnailInspector;
import com.discordia.bis.application.exception.ThumbnailRejected;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import io.imagekit.lib.Helper;
import io.imagekit.models.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Firma con el SDK oficial; descarga acotada, sin reintentos de aplicación ni logs de URLs. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class ImageKitThumbnailTransformer implements ThumbnailTransformer {
  private final Helper helper;
  private final ThumbnailSourceSigner signer;
  private final HttpClient thumbnailHttpClient;
  private final ScheduledExecutorService thumbnailReadDeadlineExecutor;
  private final StaticThumbnailInspector inspector;
  private final ConfigVault config;

  @Override
  public ThumbnailContent transform(ThumbnailJob job) {
    var source = signer.sign(job.source());
    var url = buildUrl(job, source);
    try {
      var request =
          HttpRequest.newBuilder(url).timeout(config.thumbnailHttpTimeout()).GET().build();
      var response = thumbnailHttpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
      try (var body = response.body()) {
        var timedOut = new AtomicBoolean();
        var deadline =
            thumbnailReadDeadlineExecutor.schedule(
                () -> {
                  timedOut.set(true);
                  try {
                    body.close();
                  } catch (IOException ignored) {
                    /* cierre sin datos externos */
                  }
                },
                config.thumbnailHttpTimeout().toMillis(),
                TimeUnit.MILLISECONDS);
        try {
          if (response.statusCode() != 200)
            throw new ThumbnailProviderFailure("HTTP_STATUS", response.statusCode(), null);
          if (!response
              .headers()
              .firstValue("Content-Type")
              .orElse("")
              .split(";", 2)[0]
              .strip()
              .equalsIgnoreCase(ContractVault.THUMBNAIL_CONTENT_TYPE))
            throw new ThumbnailRejected("INVALID_OUTPUT");
          if (response.headers().firstValueAsLong("Content-Length").orElse(0)
              > job.recipe().maxBytes()) throw new ThumbnailRejected("OUTPUT_TOO_LARGE");
          byte[] bytes = body.readNBytes(job.recipe().maxBytes() + 1);
          if (timedOut.get()) throw new ThumbnailProviderFailure("READ_TIMEOUT", 0, null);
          return inspector.inspect(bytes, job.recipe());
        } finally {
          deadline.cancel(false);
        }
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new ThumbnailProviderFailure("INTERRUPTED", 0, interrupted);
    } catch (IOException failure) {
      throw new ThumbnailProviderFailure("IO_FAILURE", 0, failure);
    }
  }

  /** Construye y firma sin alterar el resultado; la fuente debe provenir del firmante GCS. */
  URI buildUrl(ThumbnailJob job, URI source) {
    String endpoint = config.thumbnailEndpoint().replaceAll("/+$", "");
    String sourceUrl = source.toASCIIString();
    int query = sourceUrl.indexOf('?');
    sourceUrl = sourceUrl.substring(0, query) + "/ik-thumbnail.jpg" + sourceUrl.substring(query);
    var transform =
        Transformation.builder()
            .width(job.recipe().maxDimension())
            .height(job.recipe().maxDimension())
            .quality(job.recipe().quality())
            .format(Transformation.Format.WEBP)
            .rotation("auto")
            .raw("c-at_max")
            .build();
    return URI.create(
        helper.buildUrl(
            SrcOptions.builder()
                .urlEndpoint(endpoint)
                .src(endpoint + "/" + sourceUrl)
                .addTransformation(transform)
                .signed(true)
                .expiresIn(config.thumbnailSignedUrlTtl().toSeconds())
                .build()));
  }
}
