package com.discordia.bis.application.port.out;

import java.util.UUID;

/** Authoritative queries to Messaging and Servers Service for message attachments. */
public interface MessageAttachmentAuthorities {
  /**
   * @param uploadId attachment identity
   * @param channelId expected channel from the reservation
   * @return true when Messaging confirms that the attachment belongs to a published message
   * @throws com.discordia.bis.application.exception.AttachmentDownloadRejected on dependency
   *     failure
   */
  boolean linked(UUID uploadId, UUID channelId);

  /**
   * @param actorId authenticated reader
   * @param serverId expected server
   * @param channelId expected channel
   * @return true when the channel is a text channel and the reader has view_channels
   * @throws com.discordia.bis.application.exception.AttachmentDownloadRejected on dependency
   *     failure
   */
  boolean canRead(String actorId, UUID serverId, UUID channelId);

  /**
   * @param actorId authenticated reader
   * @param conversationId expected DM conversation from the reservation
   * @param uploadId attachment identity
   * @return true if Messaging confirms both membership and a readable, published attachment
   * @throws com.discordia.bis.application.exception.AttachmentDownloadRejected on dependency
   *     failure
   */
  boolean canReadDirectAttachment(String actorId, UUID conversationId, UUID uploadId);
}
