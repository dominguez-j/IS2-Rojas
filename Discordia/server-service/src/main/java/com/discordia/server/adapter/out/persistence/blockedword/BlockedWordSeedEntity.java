package com.discordia.server.adapter.out.persistence.blockedword;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "server_blocked_words_seed")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BlockedWordSeedEntity {

  @Id private UUID serverId;
}
