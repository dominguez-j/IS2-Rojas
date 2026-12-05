package com.discordia.server.adapter.out.persistence.channel;

import com.discordia.server.domain.model.Channel;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Generated;

@Entity
@Table(name = "channels")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChannelEntity {

  @Column(name = "channel_id")
  @Id
  @Generated
  private UUID channelId;

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(name = "category_id")
  private UUID categoryId;

  @Column(nullable = false)
  private int position;

  @Column(nullable = false)
  private String name;

  @Column private String topic;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Channel.ChannelType type;

  @Column(name = "created_by", nullable = false, length = 22)
  private String createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_by", nullable = false, length = 22)
  private String updatedBy;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Column(name = "deleted_by", length = 22)
  private String deletedBy;

  @Column(name = "deleted_at")
  private Instant deletedAt;

  @PrePersist
  protected void onCreate() {
    this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
  }
}
