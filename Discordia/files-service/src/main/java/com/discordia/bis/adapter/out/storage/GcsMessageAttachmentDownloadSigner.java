package com.discordia.bis.adapter.out.storage;

import com.discordia.bis.application.exception.AttachmentDownloadRejected;
import com.discordia.bis.application.exception.AttachmentDownloadRejected.Reason;
import com.discordia.bis.application.port.out.MessageAttachmentDownloadSigner;
import com.discordia.bis.application.usecase.messageUpload.download.DownloadMessageAttachmentUseCase;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.HttpMethod;
import com.google.cloud.storage.Storage;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;

@RequiredArgsConstructor
public final class GcsMessageAttachmentDownloadSigner implements MessageAttachmentDownloadSigner {
  private final Storage storage;
  private final ServiceAccountSigner signer;

  @Override
  public URI sign(ObjectVersion object, String filename) {
    String safe = filename.replaceAll("[\\p{Cntrl}/\\\\]", "_").strip();
    if (safe.isBlank() || ".".equals(safe) || "..".equals(safe)) safe = "attachment";
    String disposition =
        ContentDisposition.attachment().filename(safe, StandardCharsets.UTF_8).build().toString();
    try {
      return URI.create(
          storage
              .signUrl(
                  BlobInfo.newBuilder(object.bucket(), object.object(), object.generation())
                      .build(),
                  DownloadMessageAttachmentUseCase.VALIDITY_SECONDS,
                  TimeUnit.SECONDS,
                  Storage.SignUrlOption.withV4Signature(),
                  Storage.SignUrlOption.withPathStyle(),
                  Storage.SignUrlOption.httpMethod(HttpMethod.GET),
                  Storage.SignUrlOption.withQueryParams(
                      Map.of(
                          "generation",
                          Long.toString(object.generation()),
                          "response-content-disposition",
                          disposition,
                          "response-content-type",
                          "application/octet-stream")),
                  Storage.SignUrlOption.signWith(signer))
              .toString());
    } catch (RuntimeException failure) {
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    }
  }
}
