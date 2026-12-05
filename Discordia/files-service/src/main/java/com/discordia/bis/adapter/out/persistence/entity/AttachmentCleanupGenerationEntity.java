package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Mapeo JPA de message_attachment_cleanup_generation. */
@Entity
@Table(name = "message_attachment_cleanup_generation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AttachmentCleanupGenerationEntity {
  @EmbeddedId private AttachmentCleanupGenerationId id;
  private String state;

  public void recordState(String state) {
    this.state = state;
  }
}
