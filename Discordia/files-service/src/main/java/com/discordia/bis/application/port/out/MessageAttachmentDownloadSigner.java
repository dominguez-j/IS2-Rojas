package com.discordia.bis.application.port.out;

import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.net.URI;

/** Issues an exact-generation storage grant. The caller authorizes issuance. */
public interface MessageAttachmentDownloadSigner {
  /**
   * @param object confirmed bucket, key and generation
   * @param filename display filename for the attachment response
   * @return signed GET URL valid for five minutes
   * @throws com.discordia.bis.application.exception.AttachmentDownloadRejected on signing failure
   */
  URI sign(ObjectVersion object, String filename);
}
