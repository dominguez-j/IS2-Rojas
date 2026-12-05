package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Mapeo JPA de linked_attachment_deletion. */
@Entity
@Table(name = "linked_attachment_deletion")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LinkedAttachmentDeletionEntity {
  @Id
  @Column(name = "deletion_id")
  private UUID deletionId;

  @Column(name = "upload_id")
  private UUID uploadId;

  @Column(name = "message_id")
  private UUID messageId;

  @Column(name = "actor_id")
  private String actorId;

  @Column(name = "scope_type")
  private String scopeType;

  @Column(name = "scope_id")
  private UUID scopeId;

  private String result;
}
