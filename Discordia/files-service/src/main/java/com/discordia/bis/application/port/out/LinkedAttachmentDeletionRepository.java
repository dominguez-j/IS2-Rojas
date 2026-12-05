package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.LinkedAttachmentDeletion;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores identities and results so a repeated request can replay its durable outcome. */
public interface LinkedAttachmentDeletionRepository {
  /** Durable request and its optional terminal decision. */
  record Record(LinkedAttachmentDeletion command, Optional<String> result) {}

  /**
   * @param command immutable deletion identity
   * @param authorized whether the reservation matches the command
   * @return true when the request was inserted, including an authorization failure
   */
  boolean admit(LinkedAttachmentDeletion command, boolean authorized);

  /**
   * @param deletionId stable request identity
   * @return persisted request if known
   */
  Optional<Record> find(UUID deletionId);

  /**
   * @param uploadId reservation locked in the current transaction
   * @return whether this command opened authorized cleanup work
   */
  boolean openCleanup(UUID uploadId);

  /**
   * @param uploadId cleanup work checked in the caller's transaction
   * @return terminal results recorded by this transition, or an empty list while work is pending
   */
  List<Record> complete(UUID uploadId);
}
