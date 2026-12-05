package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.application.exception.ExpiredMessageUploadReservation;
import com.discordia.bis.application.exception.MessageUploadSigningFailure;
import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import com.discordia.bis.application.port.out.MessageUploadSigner;
import com.discordia.bis.application.result.MessageUploadGrant;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.HttpMethod;
import com.google.cloud.storage.Storage;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class GcsMessageUploadSigner implements MessageUploadSigner {
  private static final Map<String, String> HEADERS =
      Map.of(
          "x-goog-if-generation-match",
          "0",
          "x-goog-content-length-range",
          "1," + MessageUploadFinalization.MAX_BYTES);

  private final Storage storage;
  private final ServiceAccountSigner signer;
  private final String bucket;

  @Override
  public MessageUploadGrant sign(MessageUploadReservation reservation) {
    long seconds = Duration.between(Instant.now(), reservation.expiresAt()).toSeconds();
    if (seconds < 1) throw new ExpiredMessageUploadReservation();
    URI url;
    try {
      url =
          URI.create(
              storage
                  .signUrl(
                      BlobInfo.newBuilder(bucket, reservation.objectKey()).build(),
                      seconds,
                      TimeUnit.SECONDS,
                      Storage.SignUrlOption.withV4Signature(),
                      Storage.SignUrlOption.withPathStyle(),
                      Storage.SignUrlOption.httpMethod(HttpMethod.PUT),
                      Storage.SignUrlOption.withExtHeaders(HEADERS),
                      Storage.SignUrlOption.signWith(signer))
                  .toString());
    } catch (RuntimeException failure) {
      throw new MessageUploadSigningFailure(failure);
    }
    if (!Instant.now().isBefore(reservation.expiresAt()))
      throw new ExpiredMessageUploadReservation();
    return new MessageUploadGrant(reservation.uploadId(), url, HEADERS, reservation.expiresAt());
  }
}
