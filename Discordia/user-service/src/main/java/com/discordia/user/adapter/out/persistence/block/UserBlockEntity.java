package com.discordia.user.adapter.out.persistence.block;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_blocks")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class UserBlockEntity {
  @EmbeddedId private UserBlockId id;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;
}
