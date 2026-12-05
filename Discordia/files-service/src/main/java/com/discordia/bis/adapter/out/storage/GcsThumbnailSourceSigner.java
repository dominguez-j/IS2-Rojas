package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.adapter.exception.SourceBucketDenied;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.storage.*;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** GET V4 de generación exacta mediante IAM, sin claves Google exportadas. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class GcsThumbnailSourceSigner implements ThumbnailSourceSigner {
  private final Storage storage;
  private final ServiceAccountSigner thumbnailGoogleSigner;
  private final ConfigVault config;

  @Override
  public URI sign(ObjectVersion source) {
    if (!source.bucket().equals(config.validatedBucket())) throw new SourceBucketDenied();
    var info = BlobInfo.newBuilder(source.bucket(), source.object()).build();
    return URI.create(
        storage
            .signUrl(
                info,
                config.thumbnailSignedUrlTtl().toSeconds(),
                TimeUnit.SECONDS,
                Storage.SignUrlOption.withV4Signature(),
                Storage.SignUrlOption.withPathStyle(),
                Storage.SignUrlOption.withQueryParams(
                    Map.of("generation", Long.toString(source.generation()))),
                Storage.SignUrlOption.signWith(thumbnailGoogleSigner))
            .toString());
  }
}
