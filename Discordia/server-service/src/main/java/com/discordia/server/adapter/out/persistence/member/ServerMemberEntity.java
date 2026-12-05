package com.discordia.server.adapter.out.persistence.member;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "server_members")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServerMemberEntity {

  @EmbeddedId private ServerMemberId id;

  @Column(name = "joined_at", nullable = false)
  private Instant joinedAt;
}
