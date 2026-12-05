package com.discordia.user.adapter.out.persistence.block;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class UserBlockId implements Serializable {
  @Column(name = "blocker_username", nullable = false, length = 22)
  private String blockerUsername;

  @Column(name = "blocked_username", nullable = false, length = 22)
  private String blockedUsername;
}
